package io.github.mohith027.orderflow.events;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import io.github.mohith027.orderflow.observability.OrderTrace;
import io.opentelemetry.api.trace.StatusCode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("postgres")
@ConditionalOnProperty(name = "orderflow.events.enabled", havingValue = "true")
class EventRelay {
    private static final String TRACE_PARENT = "traceparent";
    private final Outbox outbox;
    private final Notifications notifications;
    private final KafkaTemplate<String, String> kafka;
    private final OrderTrace tracing;

    EventRelay(Outbox outbox, Notifications notifications, KafkaTemplate<String, String> kafka,
               OrderTrace tracing) {
        this.outbox = outbox;
        this.notifications = notifications;
        this.kafka = kafka;
        this.tracing = tracing;
    }

    @Scheduled(fixedDelayString = "${orderflow.events.relay-delay-ms:1000}",
            initialDelayString = "${orderflow.events.initial-delay-ms:1000}")
    void relay() {
        for (int i = 0; i < 20; i++) {
            if (!outbox.publishOne(this::publish)) break;
        }
    }

    private void publish(Outbox.Pending event) throws Exception {
        var span = tracing.publish(event.traceParent());
        try (var scope = span.makeCurrent()) {
            var message = new ProducerRecord<>(KafkaEvents.ORDERS, event.orderId().toString(),
                    Long.toString(event.eventId()));
            String traceParent = OrderTrace.currentTraceParent();
            if (traceParent != null) {
                message.headers().add(TRACE_PARENT, traceParent.getBytes(StandardCharsets.US_ASCII));
            }
            kafka.send(message).get(4, TimeUnit.SECONDS);
        } catch (Exception failure) {
            span.setStatus(StatusCode.ERROR);
            throw failure;
        } finally {
            span.end();
        }
    }

    @KafkaListener(topics = KafkaEvents.ORDERS, groupId = "orderflow-notifications-v1")
    void consume(ConsumerRecord<String, String> message) {
        var header = message.headers().lastHeader(TRACE_PARENT);
        String traceParent = header == null || header.value() == null
                ? null : new String(header.value(), StandardCharsets.US_ASCII);
        var span = tracing.consume(traceParent);
        try (var scope = span.makeCurrent()) {
            notifications.receive(UUID.fromString(message.key()), Long.parseLong(message.value()));
        } catch (RuntimeException failure) {
            span.setStatus(StatusCode.ERROR);
            throw failure;
        } finally {
            span.end();
        }
    }
}
