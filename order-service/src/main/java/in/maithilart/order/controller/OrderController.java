package in.maithilart.order.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;

import in.maithilart.common.annotation.Idempotent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.CurrentUserProvider;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.order.dto.OrderResponse;
import in.maithilart.order.dto.PlaceOrderRequest;
import in.maithilart.order.service.IOrderService;
import in.maithilart.order.stage.OrderStageRegistry;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/order/api")
public class OrderController {

	private final IOrderService orderService;
	private final CurrentUserProvider currentUserProvider;

	public OrderController(IOrderService orderService, CurrentUserProvider currentUserProvider) {
		this.orderService = orderService;
		this.currentUserProvider = currentUserProvider;
	}

	@GetMapping("/public/stages")
	public ResponseEntity<MaithilResponse<java.util.Map<String, Object>>> getOrderStages() {
		return ResponseEntity.ok(MaithilResponse.success("ORDER_STAGES_FETCHED",
				"Canonical order stages fetched", OrderStageRegistry.toMetadataPayload()));
	}

	/**
	 * Place Order from Cart
	 * @throws Exception 
	 */
	@Idempotent(ttlMinutes = 30)
	@PostMapping
	public ResponseEntity<MaithilResponse<OrderResponse>> placeOrder(@Valid @RequestBody PlaceOrderRequest request) throws Exception {

		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		OrderResponse response = orderService.placeOrder(principal.getUserId(), request);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_CREATED_EVENT,
				MaithilConstants.ORDER_CREATED_MESSAGE, response));
	}

	@GetMapping("/pending-checkout")
	public ResponseEntity<MaithilResponse<OrderResponse>> getActivePendingOrder() {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		OrderResponse response = orderService.getActivePendingOrder(principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_FETCHED_EVENT,
				MaithilConstants.ORDER_FETCHED_MESSAGE, response));
	}

	/**
	 * Get My Orders
	 */
	@GetMapping
	public ResponseEntity<MaithilResponse<List<OrderResponse>>> getOrders() {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();

		List<OrderResponse> response = orderService.getOrders(principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDERS_FETCHED_EVENT,
				MaithilConstants.ORDERS_FETCHED_MESSAGE, response));
	}
	
	@GetMapping("/admin")
	public ResponseEntity<MaithilResponse<List<OrderResponse>>> getAdminOrders() {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();

		List<OrderResponse> response = orderService.getAdminOrders(principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDERS_FETCHED_EVENT,
				MaithilConstants.ORDERS_FETCHED_MESSAGE, response));
	}

	@GetMapping("/admin/{orderId}")
	public ResponseEntity<MaithilResponse<OrderResponse>> getAdminOrder(@PathVariable UUID orderId) {
		OrderResponse response = orderService.getAdminOrder(orderId);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_FETCHED_EVENT,
				MaithilConstants.ORDER_FETCHED_MESSAGE, response));
	}

	/**
	 * Get Order By Id
	 */
	@GetMapping("/{orderId}")
	public ResponseEntity<MaithilResponse<OrderResponse>> getOrder(@PathVariable UUID orderId) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		OrderResponse response = orderService.getOrder(orderId, principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_FETCHED_EVENT,
				MaithilConstants.ORDER_FETCHED_MESSAGE, response));
	}

	/**
	 * Update Delivery Address
	 * @throws Exception 
	 */
	@PutMapping("/{orderId}/address")
	public ResponseEntity<MaithilResponse<OrderResponse>> updateAddress(@PathVariable UUID orderId,
			@Valid @RequestBody PlaceOrderRequest request) throws Exception {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		OrderResponse response = orderService.updateAddress(orderId, principal.getUserId(), request);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_ADDRESS_UPDATED_EVENT,
				MaithilConstants.ORDER_ADDRESS_UPDATED_MESSAGE, response));
	}

	/**
	 * Cancel Order
	 * @throws Exception 
	 */
	@DeleteMapping("/{orderId}")
	@Idempotent(ttlMinutes = 30)
	public ResponseEntity<MaithilResponse<OrderResponse>> cancelOrder(@PathVariable UUID orderId) throws Exception {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		OrderResponse response = orderService.cancelOrder(orderId, principal.getUserId());

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_CANCELLED_EVENT,
				MaithilConstants.ORDER_CANCELLED_MESSAGE, response));
	}

	@PatchMapping("/{orderId}/cancel")
	@Idempotent(ttlMinutes = 30)
	public ResponseEntity<MaithilResponse<OrderResponse>> cancelOrderPatch(@PathVariable UUID orderId) throws Exception {
		return cancelOrder(orderId);
	}

	/**
	 * Admin - Update Order Status
	 * @throws Exception 
	 */
	@PatchMapping("/admin/{orderId}/status/{status}")
	public ResponseEntity<MaithilResponse<OrderResponse>> updateOrderStatus(@PathVariable UUID orderId,
			@PathVariable String status) throws Exception {

		OrderResponse response = orderService.updateOrderStatus(orderId, status);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_STATUS_UPDATED_EVENT,
				MaithilConstants.ORDER_STATUS_UPDATED_MESSAGE, response));
	}

	@GetMapping("/internal/{orderId}")
	public ResponseEntity<MaithilResponse<OrderResponse>> getInternalOrder(@PathVariable UUID orderId) {

		OrderResponse response = orderService.getInternalOrder(orderId);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_FETCHED,
				MaithilConstants.ORDER_FETCHED_MESSAGE, response));
	}

	@PutMapping("/internal/{orderId}/status")
	public ResponseEntity<MaithilResponse<OrderResponse>> updateInternalStatus(@PathVariable UUID orderId,
			@RequestParam String status,
			@RequestParam(required = false) String paymentStatus) throws Exception {

		OrderResponse response = orderService.updateOrderStatus(orderId, status, paymentStatus);

		return ResponseEntity.ok(MaithilResponse.success(MaithilConstants.ORDER_UPDATED,
				MaithilConstants.ORDER_UPDATED_MESSAGE, response));
	}
}