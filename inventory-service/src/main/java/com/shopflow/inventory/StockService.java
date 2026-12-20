package com.shopflow.inventory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

@Service
public class StockService {

    public record Line(String sku, int quantity) {
    }

    /** reserved == false means nothing was changed. */
    public record Result(boolean reserved, String reason, Map<String, Long> unitPriceCents) {
        static Result rejected(String reason) {
            return new Result(false, reason, Map.of());
        }
    }

    private final ProductRepository products;
    private final ReservationRepository reservations;

    public StockService(ProductRepository products, ReservationRepository reservations) {
        this.products = products;
        this.reservations = reservations;
    }

    /**
     * Reserves every line of an order or none of them.
     *
     * <p>Rows are locked in SKU order, so two orders that share SKUs always lock them in the same
     * order and cannot deadlock. Calling this again for an order that already holds stock returns
     * the same result without taking more.
     */
    @Transactional
    public Result reserve(UUID orderId, List<Line> lines) {
        if (lines.isEmpty()) {
            return Result.rejected("order has no lines");
        }
        List<Reservation> existing = reservations.findByOrderId(orderId);
        if (!existing.isEmpty()) {
            if (existing.stream().anyMatch(Reservation::isReleased)) {
                return Result.rejected("order " + orderId + " was already released");
            }
            return new Result(true, "", prices(existing.stream().map(Reservation::getSku).toList()));
        }

        // Merge duplicate SKUs and sort for a stable lock order.
        Map<String, Integer> wanted = new TreeMap<>();
        for (Line line : lines) {
            if (line.quantity() <= 0) {
                return Result.rejected("quantity must be positive for " + line.sku());
            }
            wanted.merge(line.sku(), line.quantity(), Integer::sum);
        }

        Map<String, Long> unitPrices = new HashMap<>();
        for (Map.Entry<String, Integer> e : wanted.entrySet()) {
            Product product = products.findForUpdate(e.getKey()).orElse(null);
            if (product == null || product.getAvailable() < e.getValue()) {
                // Undo the lines already taken in this call.
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                String reason = product == null
                        ? "unknown SKU " + e.getKey()
                        : "only " + product.getAvailable() + " left of " + e.getKey();
                return Result.rejected(reason);
            }
            product.take(e.getValue());
            reservations.save(new Reservation(orderId, e.getKey(), e.getValue()));
            unitPrices.put(e.getKey(), product.getUnitPriceCents());
        }
        return new Result(true, "", unitPrices);
    }

    /** Returns the stock held for an order. Safe to call more than once. */
    @Transactional
    public boolean release(UUID orderId) {
        boolean changed = false;
        for (Reservation r : reservations.findByOrderId(orderId)) {
            if (!r.isReleased()) {
                products.findForUpdate(r.getSku()).orElseThrow().giveBack(r.getQuantity());
                r.markReleased();
                changed = true;
            }
        }
        return changed;
    }

    @Transactional(readOnly = true)
    public int available(String sku) {
        return products.findById(sku).map(Product::getAvailable).orElse(0);
    }

    private Map<String, Long> prices(List<String> skus) {
        Map<String, Long> out = new HashMap<>();
        for (Product p : products.findAllById(skus)) {
            out.put(p.getSku(), p.getUnitPriceCents());
        }
        return out;
    }
}
