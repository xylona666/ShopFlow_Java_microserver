package com.shopflow.order.api;

import com.shopflow.order.Order;
import com.shopflow.order.OrderService;
import com.shopflow.order.OrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
public class OrderController {

    public record LineRequest(@NotBlank @Size(max = 64) String sku, @Positive @Max(100) int quantity) {
    }

    public record OrderRequest(@NotBlank @Size(max = 64) String customerId,
                               @NotEmpty @Size(max = 50) List<@Valid LineRequest> lines) {
    }

    public record LineView(String sku, int quantity, Long unitPriceCents) {
    }

    public record OrderView(UUID id, String customerId, OrderStatus status, long totalCents, String reason,
                            Instant createdAt, List<LineView> lines) {
        static OrderView of(Order o) {
            return new OrderView(o.getId(), o.getCustomerId(), o.getStatus(), o.getTotalCents(), o.getReason(),
                    o.getCreatedAt(),
                    o.getLines().stream().map(l -> new LineView(l.getSku(), l.getQuantity(), l.getUnitPriceCents()))
                            .toList());
        }
    }

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    /** 201 confirmed · 409 rejected (out of stock / unknown SKU) · 503 inventory unavailable. */
    @PostMapping
    public ResponseEntity<OrderView> place(@Valid @RequestBody OrderRequest request) {
        Order order = orders.place(request.customerId(),
                request.lines().stream().map(l -> new OrderService.NewLine(l.sku(), l.quantity())).toList());
        HttpStatus status = switch (order.getStatus()) {
            case CONFIRMED -> HttpStatus.CREATED;
            case REJECTED -> HttpStatus.CONFLICT;
            case FAILED -> HttpStatus.SERVICE_UNAVAILABLE;
            case PENDING -> HttpStatus.ACCEPTED;
        };
        return ResponseEntity.status(status).location(URI.create("/orders/" + order.getId())).body(OrderView.of(order));
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderView> get(@PathVariable UUID id) {
        return orders.find(id).map(o -> ResponseEntity.ok(OrderView.of(o)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
