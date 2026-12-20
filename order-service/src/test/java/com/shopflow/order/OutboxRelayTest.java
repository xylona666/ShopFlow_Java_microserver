package com.shopflow.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopflow.contracts.OrderEvent;
import com.shopflow.order.inventory.InventoryClient;
import com.shopflow.order.outbox.OutboxRelay;
import com.shopflow.order.outbox.OutboxRepository;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        // own database, so events written by other test classes are not published here
        "spring.datasource.url=jdbc:h2:mem:orders_relay;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@EmbeddedKafka(partitions = 1, topics = OrderEvent.TOPIC)
class OutboxRelayTest {

    @Autowired
    OrderService orders;

    @Autowired
    OutboxRelay relay;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    EmbeddedKafkaBroker broker;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    InventoryClient inventory;

    @Test
    void confirmedOrderReachesKafkaKeyedByOrderId() throws Exception {
        when(inventory.reserve(any(), any()))
                .thenReturn(new InventoryClient.Reservation(true, "", Map.of("LIGHT-SET", 3900L)));
        Order order = orders.place("cust-k", List.of(new OrderService.NewLine("LIGHT-SET", 2)));

        assertThat(relay.publishPending()).isGreaterThanOrEqualTo(1);
        assertThat(outbox.findByAggregateId(order.getId())).allMatch(e -> e.getPublishedAt() != null);
        assertThat(relay.publishPending()).isZero();

        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "outbox-test",
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (Consumer<String, String> consumer =
                     new DefaultKafkaConsumerFactory<String, String>(props).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, OrderEvent.TOPIC);
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, OrderEvent.TOPIC);

            assertThat(record.key()).isEqualTo(order.getId().toString());
            OrderEvent event = json.readValue(record.value(), OrderEvent.class);
            assertThat(event.type()).isEqualTo(OrderEvent.CONFIRMED);
            assertThat(event.totalCents()).isEqualTo(7800);
        }
    }
}
