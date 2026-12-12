package in.maithilart.product.grpc;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.grpc.config.MaithilGrpcChannelFactory;
import in.maithilart.common.grpc.inventory.BulkStockRequest;
import in.maithilart.common.grpc.inventory.BulkStockResponse;
import in.maithilart.common.grpc.inventory.InventoryGrpcServiceGrpc;
import in.maithilart.common.grpc.inventory.VariantStockItem;
import in.maithilart.product.client.InventoryClient;
import in.maithilart.product.client.dto.InventoryResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class GrpcInventoryClientAdapter implements InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcInventoryClientAdapter.class);

    private final InventoryClient feignDelegate;
    private final MaithilGrpcChannelFactory channelFactory;

    public GrpcInventoryClientAdapter(
            @Qualifier("in.maithilart.product.client.InventoryClient") InventoryClient feignDelegate,
            MaithilGrpcChannelFactory channelFactory) {
        this.feignDelegate = feignDelegate;
        this.channelFactory = channelFactory;
    }

    @Override
    public MaithilResponse<List<InventoryResponse>> getBulkStocks(List<UUID> variantIds) {
        if (!channelFactory.isEnabled() || variantIds == null || variantIds.isEmpty()) {
            return feignDelegate.getBulkStocks(variantIds);
        }
        try {
            var channel = channelFactory.getChannel("inventory", "localhost:9089");
            var stub = InventoryGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);

            BulkStockRequest req = BulkStockRequest.newBuilder()
                    .addAllVariantIds(variantIds.stream().map(UUID::toString).toList())
                    .build();

            BulkStockResponse resp = stub.getBulkStocks(req);
            List<InventoryResponse> list = new ArrayList<>(resp.getItemsCount());
            for (VariantStockItem item : resp.getItemsList()) {
                InventoryResponse dto = new InventoryResponse();
                dto.setVariantId(UUID.fromString(item.getVariantId()));
                dto.setAvailableQuantity(item.getAvailableQuantity());
                list.add(dto);
            }
            return MaithilResponse.success("STOCK_FETCHED", "Bulk stock fetched via gRPC", list);
        } catch (Exception ex) {
            log.warn("gRPC inventory.getBulkStocks failed, falling back to Feign: {}", ex.getMessage());
            return feignDelegate.getBulkStocks(variantIds);
        }
    }
}
