package in.maithilart.cart.grpc;

import in.maithilart.cart.dto.CartItemResponse;
import in.maithilart.cart.dto.CartResponse;
import in.maithilart.cart.service.ICartService;
import in.maithilart.common.grpc.cart.CartGrpcServiceGrpc;
import in.maithilart.common.grpc.cart.CartItemProto;
import in.maithilart.common.grpc.cart.CartProto;
import in.maithilart.common.grpc.cart.CartUserRequest;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class CartGrpcServerImpl extends CartGrpcServiceGrpc.CartGrpcServiceImplBase {

    private final ICartService cartService;

    public CartGrpcServerImpl(ICartService cartService) {
        this.cartService = cartService;
    }

    @Override
    public void checkoutCart(CartUserRequest request, StreamObserver<CartProto> responseObserver) {
        try {
            CartResponse cart = cartService.getCart(request.getUserId());
            responseObserver.onNext(toProto(cart));
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }

    @Override
    public void clearCart(CartUserRequest request, StreamObserver<CartProto> responseObserver) {
        try {
            CartResponse cart = cartService.clearCart(request.getUserId());
            responseObserver.onNext(toProto(cart));
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }

    private static CartProto toProto(CartResponse cart) {
        CartProto.Builder b = CartProto.newBuilder()
                .setCartId(cart.getCartId() != null ? cart.getCartId().toString() : "")
                .setStatus(cart.getStatus() != null ? cart.getStatus() : "")
                .setItemTotalAmount(str(cart.getItemTotalAmount()))
                .setDiscountedItemTotalAmount(str(cart.getDiscountedItemTotalAmount()))
                .setHandlingFee(str(cart.getHandlingFee()))
                .setDeliveryPartnerFee(str(cart.getDeliveryPartnerFee()))
                .setPlatformFee(str(cart.getPlatformFee()))
                .setToPay(str(cart.getToPay()));

        if (cart.getItems() != null) {
            for (CartItemResponse item : cart.getItems()) {
                b.addItems(CartItemProto.newBuilder()
                        .setCartItemId(item.getCartItemId() != null ? item.getCartItemId().toString() : "")
                        .setProductId(item.getProductId() != null ? item.getProductId().toString() : "")
                        .setVariantId(item.getVariantId() != null ? item.getVariantId().toString() : "")
                        .setProductName(item.getProductName() != null ? item.getProductName() : "")
                        .setVariantLabel(item.getVariantLabel() != null ? item.getVariantLabel() : "")
                        .setImageUrl(item.getImageUrl() != null ? item.getImageUrl() : "")
                        .setQuantity(item.getQuantity())
                        .setUnitPrice(str(item.getUnitPrice()))
                        .setDiscountedPrice(str(item.getDiscountedPrice()))
                        .setValue(str(item.getValue()))
                        .build());
            }
        }
        return b.build();
    }

    private static String str(BigDecimal val) {
        return val != null ? val.toPlainString() : "0";
    }
}
