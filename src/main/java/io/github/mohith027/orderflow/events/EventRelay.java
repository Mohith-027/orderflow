package io.github.mohith027.orderflow.events;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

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
    private final Outbox outbox;
    private final Notifications notifications;
    private final KafkaTemplate<String, String> kafka;

    EventRelay(Outbox outbox, Notifications notifications, KafkaTemplate<String, String> kafka) {
        this.outbox = outbox;
        this.notifications = notifications;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${orderflow.events.relay-delay-ms:1000}",
            initialDelayString = "${orderflow.events.initial-delay-ms:1000}")
    void relay() {
        for (int i = 0; i < 20; i++) {
            if (!outbox.publishOne(event -> kafka.send(KafkaEvents.ORDERS,
                    event.orderId().toString(), Long.toString(event.eventId())).get(4, TimeUnit.SECONDS))) break;
        }
    }

    @KafkaListener(topics = KafkaEvents.ORDERS, groupId = "orderflow-notifications-v1")
    void consume(org.apache.kafka.clients.consumer.ConsumerRecord<String, String> message) {
        notifications.receive(UUID.fromString(message.key()), Long.parseLong(message.value()));
    }
}
