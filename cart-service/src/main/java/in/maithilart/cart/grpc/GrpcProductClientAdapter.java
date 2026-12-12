package in.maithilart.cart.grpc;

import in.maithilart.cart.client.ProductClient;
import in.maithilart.cart.client.dto.ProductResponse;
import in.maithilart.cart.client.dto.ProductVariantResponse;
import in.maithilart.common.grpc.config.MaithilGrpcChannelFactory;
import in.maithilart.common.grpc.product.ProductGrpcServiceGrpc;
import in.maithilart.common.grpc.product.ProductIdsRequest;
import in.maithilart.common.grpc.product.ProductListResponse;
import in.maithilart.common.grpc.product.ProductProto;
import in.maithilart.common.grpc.product.ProductVariantProto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class GrpcProductClientAdapter implements ProductClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcProductClientAdapter.class);

    private final ProductClient feignDelegate;
    private final MaithilGrpcChannelFactory channelFactory;

    public GrpcProductClientAdapter(
            @Qualifier("in.maithilart.cart.client.ProductClient") ProductClient feignDelegate,
            MaithilGrpcChannelFactory channelFactory) {
        this.feignDelegate = feignDelegate;
        this.channelFactory = channelFactory;
    }

    @Override
    public List<ProductResponse> getProducts(List<UUID> productIds) {
        if (!channelFactory.isEnabled() || productIds == null || productIds.isEmpty()) {
            return feignDelegate.getProducts(productIds);
        }
        try {
            var channel = channelFactory.getChannel("product", "localhost:9085");
            var stub = ProductGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);

            ProductIdsRequest req = ProductIdsRequest.newBuilder()
                    .addAllProductIds(productIds.stream().map(UUID::toString).toList())
                    .build();

            ProductListResponse resp = stub.getProductsByIds(req);
            List<ProductResponse> result = new ArrayList<>(resp.getProductsCount());
            for (ProductProto p : resp.getProductsList()) {
                ProductResponse dto = new ProductResponse();
                if (!p.getId().isBlank()) dto.setId(UUID.fromString(p.getId()));
                dto.setName(p.getName());
                dto.setSlug(p.getSlug());
                dto.setImageUrl(p.getImageUrl());
                dto.setActive(p.getActive());

                List<ProductVariantResponse> variants = new ArrayList<>(p.getVariantsCount());
                for (ProductVariantProto v : p.getVariantsList()) {
                    ProductVariantResponse vdto = new ProductVariantResponse();
                    if (!v.getId().isBlank()) vdto.setId(UUID.fromString(v.getId()));
                    vdto.setSkuCode(v.getSkuCode());
                    vdto.setPrice(parseDecimal(v.getPrice()));
                    vdto.setSalePrice(v.getSalePrice().isBlank() ? null : parseDecimal(v.getSalePrice()));
                    vdto.setActive(v.getActive());
                    vdto.setStockQuantity(v.getStockQuantity());
                    vdto.setVariantAttributes(new HashMap<>(v.getVariantAttributesMap()));
                    variants.add(vdto);
                }
                dto.setVariants(variants);
                result.add(dto);
            }
            return result;
        } catch (Exception ex) {
            log.warn("gRPC product.getProductsByIds failed, falling back to Feign: {}", ex.getMessage());
            return feignDelegate.getProducts(productIds);
        }
    }

    @Override
    public List<ProductResponse> getProductById(UUID id) {
        if (!channelFactory.isEnabled() || id == null) {
            return feignDelegate.getProductById(id);
        }
        return getProducts(List.of(id));
    }

    private static BigDecimal parseDecimal(String s) {
        if (s == null || s.isBlank()) return BigDecimal.ZERO;
        return new BigDecimal(s);
    }
}
