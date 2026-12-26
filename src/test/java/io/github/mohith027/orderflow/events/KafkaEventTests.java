package io.github.mohith027.orderflow.events;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("kafka")
@TestPropertySource(properties = {"orderflow.events.enabled=true", "orderflow.expiry.enabled=false",
        "orderflow.events.bootstrap=${ORDERFLOW_KAFKA_BOOTSTRAP:127.0.0.1:9092}", "orderflow.events.initial-delay-ms=600000"})
class KafkaEventTests extends EventApiSupport {
    @Autowired EventRelay relay;
    @Autowired KafkaTemplate<String, String> kafka;
    @Value("${orderflow.events.bootstrap}") String bootstrap;

    @Test
    void realBrokerRetriesConsumerAndDeduplicatesThenDeadLettersPoisonMessage() throws Exception {
        // PostgreSQL sequences don't roll back: the first two deliveries fail, the third commits.
        jdbc.execute("CREATE SEQUENCE test_delivery_attempts");
        jdbc.execute("""
                CREATE FUNCTION test_notification_retry() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.event_id = %d AND nextval('test_delivery_attempts') < 3 THEN
                        RAISE EXCEPTION 'Synthetic transient delivery failure';
                    END IF;
                    RETURN NEW;
                END; $$;
                """.formatted(eventId));
        jdbc.execute("CREATE TRIGGER test_notification_retry BEFORE INSERT ON local_notifications FOR EACH ROW EXECUTE FUNCTION test_notification_retry()");
        try {
            relay.relay();
            eventually(() -> count("local_notifications", eventId) == 1);
            assertThat(jdbc.queryForObject("select status from order_outbox where event_id=?", String.class, eventId))
                    .isEqualTo("PUBLISHED");
            assertThat(jdbc.queryForObject("select last_value from test_delivery_attempts", Long.class)).isEqualTo(3);
            kafka.send(KafkaEvents.ORDERS, orderId.toString(), Long.toString(eventId)).get(10, TimeUnit.SECONDS);
            // A later marker in the same partition proves the duplicate has been consumed.
            long delivered = append("ORDER_DELIVERED");
            relay.relay();
            eventually(() -> count("local_notifications", delivered) == 1);
            assertThat(count("local_notifications", eventId)).isOne();
            assertThat(count("order_event_receipts", eventId)).isOne();
        } finally {
            jdbc.execute("DROP TRIGGER test_notification_retry ON local_notifications");
            jdbc.execute("DROP FUNCTION test_notification_retry()");
            jdbc.execute("DROP SEQUENCE test_delivery_attempts");
        }

        try (var consumer = new KafkaConsumer<String, String>(Map.of(
                "bootstrap.servers", bootstrap, "group.id", "dlt-test-" + UUID.randomUUID(),
                "key.deserializer", StringDeserializer.class, "value.deserializer", StringDeserializer.class,
                "enable.auto.commit", false))) {
            List<TopicPartition> partitions = IntStream.range(0, 3)
                    .mapToObj(i -> new TopicPartition(KafkaEvents.DEAD, i)).toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            kafka.send(KafkaEvents.ORDERS, orderId.toString(), "-1").get(10, TimeUnit.SECONDS);
            eventually(() -> {
                for (var record : consumer.poll(Duration.ofMillis(250))) {
                    if (orderId.toString().equals(record.key()) && "-1".equals(record.value())) return true;
                }
                return false;
            });
        }
    }

    private void eventually(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(100);
        }
        assertThat(condition.getAsBoolean()).as("broker delivery within deadline").isTrue();
    }
}
