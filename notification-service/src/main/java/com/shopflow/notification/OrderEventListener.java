package com.shopflow.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopflow.contracts.OrderEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class OrderEventListener {

    private final ObjectMapper json;
    private final OrderEventHandler handler;

    public OrderEventListener(ObjectMapper json, OrderEventHandler handler) {
        this.json = json;
        this.handler = handler;
    }

    @KafkaListener(topics = OrderEvent.TOPIC, groupId = "${spring.kafka.consumer.group-id:notification-service}")
    public void onMessage(String payload) throws JsonProcessingException {
        handler.handle(json.readValue(payload, OrderEvent.class));
    }
}
