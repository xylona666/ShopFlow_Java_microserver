package com.shopflow.order.inventory;

import com.shopflow.contracts.inventory.InventoryServiceGrpc;
import com.shopflow.contracts.inventory.OrderLine;
import com.shopflow.contracts.inventory.ReleaseRequest;
import com.shopflow.contracts.inventory.ReserveRequest;
import com.shopflow.contracts.inventory.ReserveResponse;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GrpcInventoryClient implements InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcInventoryClient.class);

    private final ManagedChannel channel;
    private final InventoryServiceGrpc.InventoryServiceBlockingStub stub;
    private final long deadlineMs;

    public GrpcInventoryClient(@Value("${inventory.grpc-target}") String target,
                               @Value("${inventory.deadline-ms:2000}") long deadlineMs) {
        this.channel = ManagedChannelBuilder.forTarget(target).usePlaintext().build();
        this.stub = InventoryServiceGrpc.newBlockingStub(channel);
        this.deadlineMs = deadlineMs;
    }

    @Override
    public Reservation reserve(UUID orderId, List<Line> lines) {
        ReserveRequest.Builder request = ReserveRequest.newBuilder().setOrderId(orderId.toString());
        lines.forEach(l -> request.addLines(OrderLine.newBuilder().setSku(l.sku()).setQuantity(l.quantity())));
        try {
            ReserveResponse response = stub.withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS).reserve(request.build());
            return new Reservation(response.getReserved(), response.getReason(), response.getUnitPriceCentsMap());
        } catch (StatusRuntimeException e) {
            throw new InventoryUnavailableException("inventory reserve failed: " + e.getStatus(), e);
        }
    }

    @Override
    public void release(UUID orderId) {
        try {
            stub.withDeadlineAfter(deadlineMs, TimeUnit.MILLISECONDS)
                    .release(ReleaseRequest.newBuilder().setOrderId(orderId.toString()).build());
        } catch (StatusRuntimeException e) {
            log.warn("could not release reservation for order {}: {}", orderId, e.getStatus());
        }
    }

    @PreDestroy
    void close() {
        channel.shutdown();
    }
}
