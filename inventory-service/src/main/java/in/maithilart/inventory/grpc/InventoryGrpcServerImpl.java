package in.maithilart.inventory.grpc;

import in.maithilart.common.grpc.inventory.BulkStockRequest;
import in.maithilart.common.grpc.inventory.BulkStockResponse;
import in.maithilart.common.grpc.inventory.InventoryGrpcServiceGrpc;
import in.maithilart.common.grpc.inventory.VariantStockItem;
import in.maithilart.inventory.dto.InventoryResponse;
import in.maithilart.inventory.service.IInventoryService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class InventoryGrpcServerImpl extends InventoryGrpcServiceGrpc.InventoryGrpcServiceImplBase {

    private final IInventoryService inventoryService;

    public InventoryGrpcServerImpl(IInventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @Override
    public void getBulkStocks(BulkStockRequest request, StreamObserver<BulkStockResponse> responseObserver) {
        try {
            List<UUID> variantIds = request.getVariantIdsList().stream()
                    .filter(s -> s != null && !s.isBlank())
                    .map(UUID::fromString)
                    .toList();

            List<InventoryResponse> stocks = inventoryService.getAvailableStocksByVariantIds(variantIds);
            BulkStockResponse.Builder builder = BulkStockResponse.newBuilder();
            if (stocks != null) {
                for (InventoryResponse s : stocks) {
                    if (s.getVariantId() != null) {
                        builder.addItems(VariantStockItem.newBuilder()
                                .setVariantId(s.getVariantId().toString())
                                .setAvailableQuantity(s.getAvailableQuantity())
                                .build());
                    }
                }
            }
            responseObserver.onNext(builder.build());
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }
}
