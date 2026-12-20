package com.shopflow.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Product {
    @Id
    private String sku;

    @Column(nullable = false)
    private String name;

    @Column(name = "unit_price_cents", nullable = false)
    private long unitPriceCents;

    @Column(nullable = false)
    private int available;

    protected Product() {
    }

    public Product(String sku, String name, long unitPriceCents, int available) {
        this.sku = sku;
        this.name = name;
        this.unitPriceCents = unitPriceCents;
        this.available = available;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public long getUnitPriceCents() {
        return unitPriceCents;
    }

    public int getAvailable() {
        return available;
    }

    void take(int quantity) {
        if (quantity > available) {
            throw new IllegalStateException("not enough stock for " + sku);
        }
        available -= quantity;
    }

    void giveBack(int quantity) {
        available += quantity;
    }
}
