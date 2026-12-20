package com.shopflow.order.outbox;

import java.time.Clock;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishes outbox rows to Kafka, oldest first, and marks them as sent.
 *
 * <p>Delivery is at-least-once: if the process dies after Kafka accepted a message but before the
 * row is marked, the message is sent again on the next run. Consumers drop duplicates by eventId.
 * The message key is the order id, so all events of one order land on the same partition in order.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final int batchSize;

    public OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka, Clock clock,
                       @Value("${outbox.batch-size:100}") int batchSize) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    /** Returns how many events were published. Stops at the first failure so order is kept. */
    @Transactional
    public int publishPending() {
        int sent = 0;
        for (OutboxEvent event : outbox.findByPublishedAtIsNullOrderByCreatedAtAsc(Limit.of(batchSize))) {
            try {
                kafka.send(event.getTopic(), event.getAggregateId().toString(), event.getPayload())
                        .get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                log.warn("outbox publish failed for event {}, will retry: {}", event.getId(), e.toString());
                break;
            }
            event.markPublished(clock.instant());
            sent++;
        }
        return sent;
    }
}
