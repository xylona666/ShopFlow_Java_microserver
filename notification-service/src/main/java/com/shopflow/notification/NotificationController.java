package com.shopflow.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    public record NotificationView(UUID orderId, String message, Instant createdAt) {
    }

    private final NotificationRepository notifications;

    public NotificationController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public List<NotificationView> forCustomer(@RequestParam String customerId) {
        return notifications.findByCustomerIdOrderByCreatedAtDesc(customerId).stream()
                .map(n -> new NotificationView(n.getOrderId(), n.getMessage(), n.getCreatedAt()))
                .toList();
    }
}
