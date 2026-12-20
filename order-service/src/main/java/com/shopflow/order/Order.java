package com.shopflow.order;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity(name = "PurchaseOrder")
@Table(name = "orders")
public class Order {
    @Id
    private UUID id;

    @Column(name = "customer_id", nullable = false)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    @Column(name = "total_cents", nullable = false)
    private long totalCents;

    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private List<OrderLine> lines = new ArrayList<>();

    protected Order() {
    }

    public Order(UUID id, String customerId, Instant now) {
        this.id = id;
        this.customerId = customerId;
        this.status = OrderStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void addLine(String sku, int quantity) {
        lines.add(new OrderLine(this, sku, quantity));
    }

    public void confirm(Map<String, Long> unitPriceCents, Instant now) {
        requirePending();
        long total = 0;
        for (OrderLine line : lines) {
            Long price = unitPriceCents.get(line.getSku());
            if (price == null) {
                throw new IllegalStateException("inventory returned no price for " + line.getSku());
            }
            line.setUnitPriceCents(price);
            total += price * line.getQuantity();
        }
        this.totalCents = total;
        this.status = OrderStatus.CONFIRMED;
        this.updatedAt = now;
    }

    public void reject(String reason, Instant now) {
        requirePending();
        this.status = OrderStatus.REJECTED;
        this.reason = reason;
        this.updatedAt = now;
    }

    public void fail(String reason, Instant now) {
        requirePending();
        this.status = OrderStatus.FAILED;
        this.reason = reason;
        this.updatedAt = now;
    }

    private void requirePending() {
        if (status != OrderStatus.PENDING) {
            throw new IllegalStateException("order " + id + " is already " + status);
        }
    }

    public UUID getId() {
        return id;
    }

    public String getCustomerId() {
        return customerId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public long getTotalCents() {
        return totalCents;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public List<OrderLine> getLines() {
        return lines;
    }
}
