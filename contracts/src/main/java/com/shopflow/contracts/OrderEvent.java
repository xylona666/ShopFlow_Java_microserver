package com.shopflow.contracts;

import java.time.Instant;
import java.util.UUID;

/**
 * Published to Kafka by order-service (through the outbox) and consumed by notification-service.
 *
 * @param eventId    unique per event; consumers use it to drop duplicates
 * @param type       ORDER_CONFIRMED or ORDER_REJECTED
 * @param orderId    the order this event is about (also the Kafka message key, so events of one order stay in order)
 * @param customerId who placed the order
 * @param totalCents order total in cents (0 when rejected)
 * @param reason     why the order was rejected, otherwise null
 * @param occurredAt when the order changed state
 */
public record OrderEvent(
        UUID eventId,
        String type,
        UUID orderId,
        String customerId,
        long totalCents,
        String reason,
        Instant occurredAt) {

    public static final String TOPIC = "order-events";
    public static final String CONFIRMED = "ORDER_CONFIRMED";
    public static final String REJECTED = "ORDER_REJECTED";
}
