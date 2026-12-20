package com.shopflow.order;

import com.shopflow.contracts.OrderEvent;
import com.shopflow.order.inventory.InventoryClient;
import com.shopflow.order.inventory.InventoryUnavailableException;
import com.shopflow.order.outbox.OutboxWriter;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Places an order in three steps, without holding a database transaction open during the network call:
 *
 * <ol>
 *   <li>save the order as PENDING;</li>
 *   <li>ask inventory-service to reserve stock over gRPC (with a deadline);</li>
 *   <li>in one transaction, move the order to CONFIRMED or REJECTED and write the event to the outbox.</li>
 * </ol>
 *
 * <p>If inventory can't be reached, the reservation may or may not have happened (a timeout can hit
 * after the remote commit), so the order is marked FAILED and a release is sent; release is idempotent.
 */
@Service
public class OrderService {

    public record NewLine(String sku, int quantity) {
    }

    private final OrderRepository orders;
    private final InventoryClient inventory;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OrderService(OrderRepository orders, InventoryClient inventory, OutboxWriter outbox,
                        TransactionTemplate tx, Clock clock) {
        this.orders = orders;
        this.inventory = inventory;
        this.outbox = outbox;
        this.tx = tx;
        this.clock = clock;
    }

    public Order place(String customerId, List<NewLine> lines) {
        UUID id = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            Order order = new Order(id, customerId, clock.instant());
            lines.forEach(l -> order.addLine(l.sku(), l.quantity()));
            orders.save(order);
        });

        InventoryClient.Reservation reservation;
        try {
            reservation = inventory.reserve(id,
                    lines.stream().map(l -> new InventoryClient.Line(l.sku(), l.quantity())).toList());
        } catch (InventoryUnavailableException e) {
            inventory.release(id);
            return tx.execute(s -> {
                Order order = orders.findById(id).orElseThrow();
                order.fail("inventory service unavailable", clock.instant());
                return order;
            });
        }

        return tx.execute(s -> {
            Order order = orders.findById(id).orElseThrow();
            if (reservation.reserved()) {
                order.confirm(reservation.unitPriceCents(), clock.instant());
                outbox.orderChanged(order, OrderEvent.CONFIRMED, clock.instant());
            } else {
                order.reject(reservation.reason(), clock.instant());
                outbox.orderChanged(order, OrderEvent.REJECTED, clock.instant());
            }
            return order;
        });
    }

    public Optional<Order> find(UUID id) {
        return orders.findById(id);
    }
}
