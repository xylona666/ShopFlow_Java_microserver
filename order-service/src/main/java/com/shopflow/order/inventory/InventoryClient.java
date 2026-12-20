package com.shopflow.order.inventory;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What order-service needs from inventory-service. */
public interface InventoryClient {

    record Line(String sku, int quantity) {
    }

    record Reservation(boolean reserved, String reason, Map<String, Long> unitPriceCents) {
    }

    /** @throws InventoryUnavailableException if inventory-service can't be reached or times out */
    Reservation reserve(UUID orderId, List<Line> lines);

    /** Best effort; safe to call even if nothing was reserved. */
    void release(UUID orderId);
}
