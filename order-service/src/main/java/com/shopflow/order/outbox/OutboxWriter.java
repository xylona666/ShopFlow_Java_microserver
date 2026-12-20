package com.shopflow.order.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopflow.contracts.OrderEvent;
import com.shopflow.order.Order;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records an order event in the outbox. Must run inside the transaction that changed the order. */
@Component
public class OutboxWriter {

    private final OutboxRepository outbox;
    private final ObjectMapper json;

    public OutboxWriter(OutboxRepository outbox, ObjectMapper json) {
        this.outbox = outbox;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void orderChanged(Order order, String type, Instant now) {
        OrderEvent event = new OrderEvent(UUID.randomUUID(), type, order.getId(), order.getCustomerId(),
                order.getTotalCents(), order.getReason(), now);
        try {
            outbox.save(new OutboxEvent(event.eventId(), order.getId(), OrderEvent.TOPIC,
                    json.writeValueAsString(event), now));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not serialise " + event, e);
        }
    }
}
