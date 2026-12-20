package com.shopflow.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopflow.contracts.OrderEvent;
import com.shopflow.order.inventory.InventoryClient;
import com.shopflow.order.inventory.InventoryUnavailableException;
import com.shopflow.order.outbox.OutboxEvent;
import com.shopflow.order.outbox.OutboxRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class OrderServiceTest {

    @Autowired
    OrderService service;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    InventoryClient inventory;

    private OrderEvent onlyEventFor(Order order) throws Exception {
        List<OutboxEvent> events = outbox.findByAggregateId(order.getId());
        assertThat(events).hasSize(1);
        return json.readValue(events.get(0).getPayload(), OrderEvent.class);
    }

    @Test
    void confirmedOrderGetsPricesTotalAndAnEvent() throws Exception {
        when(inventory.reserve(any(), any())).thenReturn(
                new InventoryClient.Reservation(true, "", Map.of("HELMET-M", 5900L, "LIGHT-SET", 3900L)));

        Order order = service.place("cust-1", List.of(
                new OrderService.NewLine("HELMET-M", 2), new OrderService.NewLine("LIGHT-SET", 1)));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getTotalCents()).isEqualTo(2 * 5900 + 3900);
        OrderEvent event = onlyEventFor(order);
        assertThat(event.type()).isEqualTo(OrderEvent.CONFIRMED);
        assertThat(event.totalCents()).isEqualTo(15700);
        assertThat(event.customerId()).isEqualTo("cust-1");
    }

    @Test
    void outOfStockOrderIsRejectedWithReason() throws Exception {
        when(inventory.reserve(any(), any())).thenReturn(
                new InventoryClient.Reservation(false, "only 3 left of PUMP-FLOOR", Map.of()));

        Order order = service.place("cust-2", List.of(new OrderService.NewLine("PUMP-FLOOR", 5)));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(order.getReason()).contains("only 3 left");
        assertThat(onlyEventFor(order).type()).isEqualTo(OrderEvent.REJECTED);
    }

    @Test
    void inventoryDownMarksOrderFailedAndReleases() {
        when(inventory.reserve(any(), any())).thenThrow(new InventoryUnavailableException("down", null));

        Order order = service.place("cust-3", List.of(new OrderService.NewLine("HELMET-M", 1)));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        verify(inventory).release(eq(order.getId()));
        assertThat(outbox.findByAggregateId(order.getId())).isEmpty();
    }
}
