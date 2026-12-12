package in.maithilart.order.grpc;

import in.maithilart.common.grpc.order.OrderGrpcServiceGrpc;
import in.maithilart.common.grpc.order.OrderIdRequest;
import in.maithilart.common.grpc.order.OrderProto;
import in.maithilart.common.grpc.order.UpdateOrderStatusRequest;
import in.maithilart.order.dto.OrderResponse;
import in.maithilart.order.service.IOrderService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class OrderGrpcServerImpl extends OrderGrpcServiceGrpc.OrderGrpcServiceImplBase {

    private final IOrderService orderService;

    public OrderGrpcServerImpl(IOrderService orderService) {
        this.orderService = orderService;
    }

    @Override
    public void getOrder(OrderIdRequest request, StreamObserver<OrderProto> responseObserver) {
        try {
            OrderResponse order = orderService.getInternalOrder(UUID.fromString(request.getOrderId()));
            responseObserver.onNext(toProto(order));
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }

    @Override
    public void updateOrderStatus(UpdateOrderStatusRequest request, StreamObserver<OrderProto> responseObserver) {
        try {
            UUID orderId = UUID.fromString(request.getOrderId());
            OrderResponse updated = (request.getPaymentStatus() != null && !request.getPaymentStatus().isBlank())
                    ? orderService.updateOrderStatus(orderId, request.getStatus(), request.getPaymentStatus())
                    : orderService.updateOrderStatus(orderId, request.getStatus());
            responseObserver.onNext(toProto(updated));
            responseObserver.onCompleted();
        } catch (Exception ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).withCause(ex).asRuntimeException());
        }
    }

    private static OrderProto toProto(OrderResponse order) {
        return OrderProto.newBuilder()
                .setOrderId(order.getOrderId() != null ? order.getOrderId().toString() : "")
                .setUserId(order.getUserId() != null ? order.getUserId().toString() : "")
                .setStatus(order.getStatus() != null ? order.getStatus() : "")
                .setPaymentStatus(order.getPaymentStatus() != null ? order.getPaymentStatus() : "")
                .setTotalAmount(order.getToPay() != null ? order.getToPay().toPlainString() : "0")
                .build();
    }
}
