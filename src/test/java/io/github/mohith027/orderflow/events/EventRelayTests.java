package io.github.mohith027.orderflow.events;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import io.github.mohith027.orderflow.observability.OrderTrace;
import io.opentelemetry.api.trace.Span;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EventRelayTests {
    @Mock Outbox outbox;
    @Mock Notifications notifications;
    @Mock KafkaTemplate<String, String> kafka;
    @Mock OrderTrace tracing;
    @Captor ArgumentCaptor<ProducerRecord<String, String>> record;

    @Test
    void aFailedBrokerAcknowledgementReachesTheOutboxAndStopsTheBatch() {
        var event = new Outbox.Pending(42L, UUID.randomUUID(), 0, null);
        var unavailable = new IllegalStateException("Synthetic broker outage");
        given(tracing.publish(null)).willReturn(Span.getInvalid());
        given(kafka.send(org.mockito.ArgumentMatchers.<ProducerRecord<String, String>>any())).willReturn(CompletableFuture.failedFuture(unavailable));
        given(outbox.publishOne(any())).willAnswer(invocation -> {
            Outbox.Sender send = invocation.getArgument(0);
            assertThatThrownBy(() -> send.send(event))
                    .isInstanceOf(ExecutionException.class).hasCause(unavailable);
            return false;
        });

        new EventRelay(outbox, notifications, kafka, tracing).relay();

        verify(outbox).publishOne(any());
        verify(kafka).send(record.capture());
        assertThat(record.getValue().topic()).isEqualTo(KafkaEvents.ORDERS);
        assertThat(record.getValue().key()).isEqualTo(event.orderId().toString());
        assertThat(record.getValue().value()).isEqualTo("42");
    }
}
