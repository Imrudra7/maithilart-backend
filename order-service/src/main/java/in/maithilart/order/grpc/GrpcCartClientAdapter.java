package in.maithilart.order.grpc;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.grpc.cart.CartGrpcServiceGrpc;
import in.maithilart.common.grpc.cart.CartItemProto;
import in.maithilart.common.grpc.cart.CartProto;
import in.maithilart.common.grpc.cart.CartUserRequest;
import in.maithilart.common.grpc.config.MaithilGrpcChannelFactory;
import in.maithilart.order.client.CartClient;
import in.maithilart.order.client.dto.CartItemResponse;
import in.maithilart.order.client.dto.CartResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class GrpcCartClientAdapter implements CartClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcCartClientAdapter.class);

    private final CartClient feignDelegate;
    private final MaithilGrpcChannelFactory channelFactory;

    public GrpcCartClientAdapter(
            @Qualifier("in.maithilart.order.client.CartClient") CartClient feignDelegate,
            MaithilGrpcChannelFactory channelFactory) {
        this.feignDelegate = feignDelegate;
        this.channelFactory = channelFactory;
    }

    @Override
    public MaithilResponse<CartResponse> checkoutCart(String userId) {
        if (!channelFactory.isEnabled()) {
            return feignDelegate.checkoutCart(userId);
        }
        try {
            var channel = channelFactory.getChannel("cart", "localhost:9086");
            var stub = CartGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);
            CartProto proto = stub.checkoutCart(CartUserRequest.newBuilder().setUserId(userId).build());
            return MaithilResponse.success("CART_FETCHED", "Cart fetched via gRPC", fromProto(proto));
        } catch (Exception ex) {
            log.warn("gRPC cart.checkoutCart failed, falling back to Feign: {}", ex.getMessage());
            return feignDelegate.checkoutCart(userId);
        }
    }

    @Override
    public MaithilResponse<CartResponse> clearCart(String userId) {
        if (!channelFactory.isEnabled()) {
            return feignDelegate.clearCart(userId);
        }
        try {
            var channel = channelFactory.getChannel("cart", "localhost:9086");
            var stub = CartGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);
            CartProto proto = stub.clearCart(CartUserRequest.newBuilder().setUserId(userId).build());
            return MaithilResponse.success("CART_CLEARED", "Cart cleared via gRPC", fromProto(proto));
        } catch (Exception ex) {
            log.warn("gRPC cart.clearCart failed, falling back to Feign: {}", ex.getMessage());
            return feignDelegate.clearCart(userId);
        }
    }

    private static CartResponse fromProto(CartProto p) {
        CartResponse dto = new CartResponse();
        if (!p.getCartId().isBlank()) dto.setCartId(UUID.fromString(p.getCartId()));
        dto.setStatus(p.getStatus());
        dto.setItemTotalAmount(dec(p.getItemTotalAmount()));
        dto.setDiscountedItemTotalAmount(dec(p.getDiscountedItemTotalAmount()));
        dto.setHandlingFee(dec(p.getHandlingFee()));
        dto.setDeliveryPartnerFee(dec(p.getDeliveryPartnerFee()));
        dto.setPlatformFee(dec(p.getPlatformFee()));
        dto.setToPay(dec(p.getToPay()));

        List<CartItemResponse> items = new ArrayList<>(p.getItemsCount());
        for (CartItemProto item : p.getItemsList()) {
            CartItemResponse idto = new CartItemResponse();
            if (!item.getCartItemId().isBlank()) idto.setCartItemId(UUID.fromString(item.getCartItemId()));
            if (!item.getProductId().isBlank()) idto.setProductId(UUID.fromString(item.getProductId()));
            if (!item.getVariantId().isBlank()) idto.setVariantId(UUID.fromString(item.getVariantId()));
            idto.setProductName(item.getProductName());
            idto.setVariantLabel(item.getVariantLabel());
            idto.setImageUrl(item.getImageUrl());
            idto.setQuantity(item.getQuantity());
            idto.setUnitPrice(dec(item.getUnitPrice()));
            idto.setDiscountedPrice(dec(item.getDiscountedPrice()));
            idto.setValue(dec(item.getValue()));
            items.add(idto);
        }
        dto.setItems(items);
        return dto;
    }

    private static BigDecimal dec(String s) {
        return (s == null || s.isBlank()) ? BigDecimal.ZERO : new BigDecimal(s);
    }
}
