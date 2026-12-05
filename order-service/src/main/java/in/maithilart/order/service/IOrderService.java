package in.maithilart.order.service;

import java.util.List;
import java.util.UUID;

import in.maithilart.order.dto.OrderResponse;
import in.maithilart.order.dto.PlaceOrderRequest;

public interface IOrderService {



	List<OrderResponse> getOrders(String userId);

	OrderResponse getOrder(UUID orderId, String userId);

	OrderResponse updateAddress(UUID orderId, String userId, PlaceOrderRequest request)throws Exception;

	OrderResponse cancelOrder(UUID orderId, String userId) throws Exception;

	OrderResponse updateOrderStatus(UUID orderId, String status)throws Exception;

	OrderResponse updateOrderStatus(UUID orderId, String status, String paymentStatus)throws Exception;

	OrderResponse getActivePendingOrder(String userId);

	OrderResponse placeOrder(String userId, PlaceOrderRequest request) throws Exception;

	OrderResponse getInternalOrder(UUID orderId);

	OrderResponse getAdminOrder(UUID orderId);

	List<OrderResponse> getAdminOrders(String userId);

}