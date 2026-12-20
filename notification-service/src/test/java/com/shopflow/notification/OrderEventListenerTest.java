package com.shopflow.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopflow.contracts.OrderEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;

@SpringBootTest
@EmbeddedKafka(partitions = 1, topics = {OrderEvent.TOPIC, OrderEvent.TOPIC + ".DLT"})
class OrderEventListenerTest {

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    NotificationRepository notifications;

    @Autowired
    ObjectMapper json;

    private OrderEvent event(String type, long totalCents, String reason) {
        return new OrderEvent(UUID.randomUUID(), type, UUID.randomUUID(), "cust-n", totalCents, reason, Instant.now());
    }

    private void send(OrderEvent e) throws Exception {
        kafka.send(OrderEvent.TOPIC, e.orderId().toString(), json.writeValueAsString(e)).get();
    }

    @Test
    void duplicateDeliveryCreatesOneNotification() throws Exception {
        OrderEvent confirmed = event(OrderEvent.CONFIRMED, 15700, null);
        OrderEvent marker = event(OrderEvent.REJECTED, 0, "out of stock");

        send(confirmed);
        send(confirmed);
        kafka.send(OrderEvent.TOPIC, "bad", "{not json").get();
        send(marker);

        // One partition, so once the marker is handled everything sent before it has been too.
        await().atMost(Duration.ofSeconds(20)).until(() -> notifications.countByOrderId(marker.orderId()) == 1);
        assertThat(notifications.countByOrderId(confirmed.orderId())).isEqualTo(1);
        assertThat(notifications.findByCustomerIdOrderByCreatedAtDesc("cust-n"))
                .extracting(Notification::getMessage)
                .anyMatch(m -> m.contains("confirmed. Total: $157.00"))
                .anyMatch(m -> m.contains("could not be placed: out of stock"));
    }

    @Test
    void messageFormatting() {
        OrderEvent e = new OrderEvent(UUID.randomUUID(), OrderEvent.CONFIRMED,
                UUID.fromString("12345678-0000-0000-0000-000000000000"), "c", 129905, null, Instant.now());
        assertThat(OrderEventHandler.message(e)).isEqualTo("Order 12345678 confirmed. Total: $1299.05");
    }
}
