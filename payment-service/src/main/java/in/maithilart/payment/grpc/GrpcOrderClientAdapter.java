package in.maithilart.payment.grpc;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.grpc.config.MaithilGrpcChannelFactory;
import in.maithilart.common.grpc.order.OrderGrpcServiceGrpc;
import in.maithilart.common.grpc.order.OrderIdRequest;
import in.maithilart.common.grpc.order.OrderProto;
import in.maithilart.common.grpc.order.UpdateOrderStatusRequest;
import in.maithilart.payment.client.OrderClient;
import in.maithilart.payment.client.dto.OrderResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Primary
public class GrpcOrderClientAdapter implements OrderClient {

    private static final Logger log = LoggerFactory.getLogger(GrpcOrderClientAdapter.class);

    private final OrderClient feignDelegate;
    private final MaithilGrpcChannelFactory channelFactory;

    public GrpcOrderClientAdapter(
            @Qualifier("in.maithilart.payment.client.OrderClient") OrderClient feignDelegate,
            MaithilGrpcChannelFactory channelFactory) {
        this.feignDelegate = feignDelegate;
        this.channelFactory = channelFactory;
    }

    @Override
    public MaithilResponse<OrderResponse> getOrder(UUID orderId) {
        if (!channelFactory.isEnabled()) {
            return feignDelegate.getOrder(orderId);
        }
        try {
            var channel = channelFactory.getChannel("order", "localhost:9087");
            var stub = OrderGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);
            OrderProto proto = stub.getOrder(OrderIdRequest.newBuilder().setOrderId(orderId.toString()).build());
            return MaithilResponse.success("ORDER_FETCHED", "Order fetched via gRPC", fromProto(proto));
        } catch (Exception ex) {
            log.warn("gRPC order.getOrder failed, falling back to Feign: {}", ex.getMessage());
            return feignDelegate.getOrder(orderId);
        }
    }

    @Override
    public MaithilResponse<OrderResponse> updateOrderStatus(UUID orderId, String status) {
        return updateOrderStatus(orderId, status, null);
    }

    @Override
    public MaithilResponse<OrderResponse> updateOrderStatus(UUID orderId, String status, String paymentStatus) {
        if (!channelFactory.isEnabled()) {
            return paymentStatus != null
                    ? feignDelegate.updateOrderStatus(orderId, status, paymentStatus)
                    : feignDelegate.updateOrderStatus(orderId, status);
        }
        try {
            var channel = channelFactory.getChannel("order", "localhost:9087");
            var stub = OrderGrpcServiceGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(channelFactory.getDeadlineMs(), TimeUnit.MILLISECONDS);
            UpdateOrderStatusRequest.Builder req = UpdateOrderStatusRequest.newBuilder()
                    .setOrderId(orderId.toString())
                    .setStatus(status != null ? status : "");
            if (paymentStatus != null) {
                req.setPaymentStatus(paymentStatus);
            }
            OrderProto proto = stub.updateOrderStatus(req.build());
            return MaithilResponse.success("ORDER_UPDATED", "Order updated via gRPC", fromProto(proto));
        } catch (Exception ex) {
            log.warn("gRPC order.updateOrderStatus failed, falling back to Feign: {}", ex.getMessage());
            return paymentStatus != null
                    ? feignDelegate.updateOrderStatus(orderId, status, paymentStatus)
                    : feignDelegate.updateOrderStatus(orderId, status);
        }
    }

    private static OrderResponse fromProto(OrderProto p) {
        OrderResponse dto = new OrderResponse();
        if (!p.getOrderId().isBlank()) dto.setOrderId(UUID.fromString(p.getOrderId()));
        if (!p.getUserId().isBlank()) dto.setUserId(UUID.fromString(p.getUserId()));
        dto.setStatus(p.getStatus());
        dto.setPaymentStatus(p.getPaymentStatus());
        dto.setToPay(p.getTotalAmount().isBlank() ? BigDecimal.ZERO : new BigDecimal(p.getTotalAmount()));
        return dto;
    }
}
