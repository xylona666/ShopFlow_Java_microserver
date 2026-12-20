package com.shopflow.inventory;

import com.shopflow.contracts.inventory.GetStockRequest;
import com.shopflow.contracts.inventory.GetStockResponse;
import com.shopflow.contracts.inventory.InventoryServiceGrpc;
import com.shopflow.contracts.inventory.ReleaseRequest;
import com.shopflow.contracts.inventory.ReleaseResponse;
import com.shopflow.contracts.inventory.ReserveRequest;
import com.shopflow.contracts.inventory.ReserveResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class InventoryGrpcService extends InventoryServiceGrpc.InventoryServiceImplBase {

    private final StockService stock;

    public InventoryGrpcService(StockService stock) {
        this.stock = stock;
    }

    @Override
    public void reserve(ReserveRequest request, StreamObserver<ReserveResponse> responses) {
        UUID orderId = parseOrderId(request.getOrderId(), responses);
        if (orderId == null) {
            return;
        }
        var lines = request.getLinesList().stream()
                .map(l -> new StockService.Line(l.getSku(), l.getQuantity()))
                .toList();
        StockService.Result result = stock.reserve(orderId, lines);
        responses.onNext(ReserveResponse.newBuilder()
                .setReserved(result.reserved())
                .setReason(result.reason())
                .putAllUnitPriceCents(result.unitPriceCents())
                .build());
        responses.onCompleted();
    }

    @Override
    public void release(ReleaseRequest request, StreamObserver<ReleaseResponse> responses) {
        UUID orderId = parseOrderId(request.getOrderId(), responses);
        if (orderId == null) {
            return;
        }
        responses.onNext(ReleaseResponse.newBuilder().setReleased(stock.release(orderId)).build());
        responses.onCompleted();
    }

    @Override
    public void getStock(GetStockRequest request, StreamObserver<GetStockResponse> responses) {
        responses.onNext(GetStockResponse.newBuilder()
                .setSku(request.getSku())
                .setAvailable(stock.available(request.getSku()))
                .build());
        responses.onCompleted();
    }

    private static UUID parseOrderId(String raw, StreamObserver<?> responses) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            responses.onError(Status.INVALID_ARGUMENT.withDescription("order_id must be a UUID").asRuntimeException());
            return null;
        }
    }
}
