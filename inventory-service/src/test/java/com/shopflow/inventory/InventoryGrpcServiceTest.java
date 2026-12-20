package com.shopflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shopflow.contracts.inventory.GetStockRequest;
import com.shopflow.contracts.inventory.InventoryServiceGrpc;
import com.shopflow.contracts.inventory.OrderLine;
import com.shopflow.contracts.inventory.ReleaseRequest;
import com.shopflow.contracts.inventory.ReserveRequest;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class InventoryGrpcServiceTest {

    @Autowired
    InventoryGrpcService service;

    Server server;
    ManagedChannel channel;
    InventoryServiceGrpc.InventoryServiceBlockingStub client;

    @BeforeEach
    void start() throws Exception {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).directExecutor().addService(service).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        client = InventoryServiceGrpc.newBlockingStub(channel);
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void reserveAndReleaseOverGrpc() {
        String order = UUID.randomUUID().toString();
        int before = client.getStock(GetStockRequest.newBuilder().setSku("BIKE-GRAVEL-56").build()).getAvailable();

        var reserved = client.reserve(ReserveRequest.newBuilder()
                .setOrderId(order)
                .addLines(OrderLine.newBuilder().setSku("BIKE-GRAVEL-56").setQuantity(1))
                .build());
        assertThat(reserved.getReserved()).isTrue();
        assertThat(reserved.getUnitPriceCentsMap()).containsEntry("BIKE-GRAVEL-56", 149900L);

        assertThat(client.release(ReleaseRequest.newBuilder().setOrderId(order).build()).getReleased()).isTrue();
        assertThat(client.getStock(GetStockRequest.newBuilder().setSku("BIKE-GRAVEL-56").build()).getAvailable())
                .isEqualTo(before);
    }

    @Test
    void badOrderIdIsInvalidArgument() {
        assertThatThrownBy(() -> client.reserve(ReserveRequest.newBuilder().setOrderId("not-a-uuid").build()))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(e -> ((StatusRuntimeException) e).getStatus().getCode())
                .isEqualTo(Status.Code.INVALID_ARGUMENT);
    }
}
