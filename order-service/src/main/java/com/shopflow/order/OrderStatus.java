package com.shopflow.order;

public enum OrderStatus {
    /** Saved, waiting for inventory. */
    PENDING,
    /** Stock reserved. */
    CONFIRMED,
    /** Inventory said no (out of stock, unknown SKU). */
    REJECTED,
    /** Inventory could not be reached; any partial reservation was released. */
    FAILED
}
