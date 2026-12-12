package in.maithilart.product.grpc;

import in.maithilart.common.grpc.product.ProductGrpcServiceGrpc;
import in.maithilart.common.grpc.product.ProductIdsRequest;
import in.maithilart.common.grpc.product.ProductListResponse;
import in.maithilart.common.grpc.product.ProductProto;
import in.maithilart.common.grpc.product.ProductVariantProto;
import in.maithilart.product.dto.ProductResponse;
import in.maithilart.product.dto.ProductVariantResponse;
import in.maithilart.product.service.IProductService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class ProductGrpcServerImpl extends ProductGrpcServiceGrpc.ProductGrpcServiceImplBase {

    private final IProductService productService;

    public ProductGrpcServerImpl(IProductService productService) {
        this.productService = productService;
    }

    @Override
    public void getProductsByIds(ProductIdsRequest request, StreamObserver<ProductListResponse> responseObserver) {
        try {
            List<UUID> ids = request.getProductIdsList().stream()
                    .filter(s -> s != null && !s.isBlank())
                    .map(UUID::fromString)
                    .toList();

            List<ProductResponse> products = productService.getProductsByIds(ids);
            ProductListResponse.Builder respBuilder = ProductListResponse.newBuilder();
            if (products != null) {
                for (ProductResponse p : products) {
                    ProductProto.Builder pb = ProductProto.newBuilder()
                            .setId(p.getId() != null ? p.getId().toString() : "")
                            .setName(p.getName() != null ? p.getName() : "")
                            .setSlug(p.getSlug() != null ? p.getSlug() : "")
                            .setImageUrl(p.getImageUrl() != null ? p.getImageUrl() : "")
                            .setActive(p.isActive());

                    if (p.getVariants() != null) {
                        for (ProductVariantResponse v : p.getVariants()) {
                            ProductVariantProto.Builder vb = ProductVariantProto.newBuilder()
                                    .setId(v.getId() != null ? v.getId().toString() : "")
                                    .setSkuCode(v.getSkuCode() != null ? v.getSkuCode() : "")
                                    .setPrice(v.getPrice() != null ? v.getPrice().toPlainString() : "0")
                                    .setSalePrice(v.getSalePrice() != null ? v.getSalePrice().toPlainString() : "")
                                    .setActive(v.isActive())
                                    .setStockQuantity(v.getStockQuantity());
                            if (v.getVariantAttributes() != null) {
                                for (Map.Entry<String, Object> entry : v.getVariantAttributes().entrySet()) {
                                    if (entry.getKey() != null && entry.getValue() != null) {
                                        vb.putVariantAttributes(entry.getKey(), String.valueOf(entry.getValue()));
                                    }
                                }
                            }
                            pb.addVariants(vb.build());
                        }
                    }
                    respBuilder.addProducts(pb.build());
                }
            }
            responseObserver.onNext(respBuilder.build());
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }
}
