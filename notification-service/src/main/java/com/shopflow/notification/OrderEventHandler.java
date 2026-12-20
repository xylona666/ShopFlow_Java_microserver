package com.shopflow.notification;

import com.shopflow.contracts.OrderEvent;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Turns an order event into a customer notification, exactly once per eventId. */
@Service
public class OrderEventHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderEventHandler.class);

    private final ProcessedEventRepository processed;
    private final NotificationRepository notifications;
    private final Clock clock;

    public OrderEventHandler(ProcessedEventRepository processed, NotificationRepository notifications, Clock clock) {
        this.processed = processed;
        this.notifications = notifications;
        this.clock = clock;
    }

    /**
     * The dedupe row and the notification are written in one transaction. If two copies of an event
     * race, the second insert hits the primary key, its transaction rolls back, and the retry sees the
     * event as already processed.
     */
    @Transactional
    public boolean handle(OrderEvent event) {
        if (processed.existsById(event.eventId())) {
            log.info("skipping duplicate event {}", event.eventId());
            return false;
        }
        processed.saveAndFlush(new ProcessedEvent(event.eventId(), clock.instant()));
        notifications.save(new Notification(event.orderId(), event.customerId(), message(event), clock.instant()));
        return true;
    }

    static String message(OrderEvent event) {
        String shortId = event.orderId().toString().substring(0, 8);
        return switch (event.type()) {
            case OrderEvent.CONFIRMED -> "Order %s confirmed. Total: $%d.%02d"
                    .formatted(shortId, event.totalCents() / 100, event.totalCents() % 100);
            case OrderEvent.REJECTED -> "Order %s could not be placed: %s".formatted(shortId, event.reason());
            default -> "Order %s updated (%s)".formatted(shortId, event.type());
        };
    }
}
