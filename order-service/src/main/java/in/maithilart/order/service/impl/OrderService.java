package in.maithilart.order.service.impl;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;


import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.order.client.CartClient;
import in.maithilart.order.client.dto.CartItemResponse;
import in.maithilart.order.client.dto.CartResponse;
import in.maithilart.order.dto.OrderAddressResponse;
import in.maithilart.order.dto.OrderItemResponse;
import in.maithilart.order.dto.OrderResponse;
import in.maithilart.order.dto.PlaceOrderRequest;
import in.maithilart.order.entity.Order;
import in.maithilart.order.entity.OrderAddress;
import in.maithilart.order.entity.OrderAddressHistory;
import in.maithilart.order.entity.OrderItem;
import in.maithilart.order.repository.OrderAddressHistoryRepository;
import in.maithilart.order.repository.OrderAddressRepository;
import in.maithilart.order.repository.OrderItemRepository;
import in.maithilart.order.repository.OrderRepository;
import in.maithilart.order.service.IOrderService;
import in.maithilart.order.util.OrderCurrentUserProvider;
import in.maithilart.order.util.OrderEventMetadataProvider;

@Service
@Transactional
public class OrderService implements IOrderService {

	private static final Set<Object> VALID_ORDER_STATUS = Set.of(MaithilConstants.ORDER_PAYMENT_PENDING,
			MaithilConstants.ORDER_CONFIRMED, MaithilConstants.ORDER_PROCESSING, MaithilConstants.ORDER_PACKED,
			MaithilConstants.ORDER_SHIPPED, MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT,
			MaithilConstants.ORDER_DELIVERED, MaithilConstants.ORDER_CANCELLED,
			MaithilConstants.ORDER_PAYMENT_FAILED);

	private final OrderRepository orderRepository;

	private final OrderItemRepository orderItemRepository;

	private final OrderAddressRepository orderAddressRepository;

	private final OrderAddressHistoryRepository orderAddressHistoryRepository;

	private final CartClient cartClient;

	private final OrderEventMetadataProvider eventMetadataProvider;
	
	private final OrderCurrentUserProvider currentUserProvider;

	public OrderService(OrderRepository orderRepository, OrderItemRepository orderItemRepository,
			OrderAddressRepository orderAddressRepository, OrderAddressHistoryRepository orderAddressHistoryRepository,
			CartClient cartClient, OrderEventMetadataProvider eventMetadataProvider, OrderCurrentUserProvider currentUserProvider) {

		this.orderRepository = orderRepository;
		this.orderItemRepository = orderItemRepository;
		this.orderAddressRepository = orderAddressRepository;
		this.orderAddressHistoryRepository = orderAddressHistoryRepository;
		this.cartClient = cartClient;
		this.eventMetadataProvider = eventMetadataProvider;
		this.currentUserProvider = currentUserProvider;
	}

	@Override
	@Transactional(readOnly = true)
	public OrderResponse getOrder(UUID orderId, String userId) {

		Order order = orderRepository.findByIdAndUserId(orderId, UUID.fromString(userId)).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		OrderAddress address = orderAddressRepository.findByOrderId(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_ADDRESS_NOT_FOUND));

		List<OrderItem> orderItems = orderItemRepository.findByOrderId(orderId);

		OrderResponse response = new OrderResponse();

		response.setOrderId(order.getId());
		response.setStatus(order.getStatus());

		response.setItemTotalAmount(order.getSubtotalAmount());
		response.setDiscountedItemTotalAmount(order.getSubtotalAmount().subtract(
				order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO));
		response.setHandlingFee(order.getHandlingFee());
		response.setPlatformFee(order.getPlatformFee());
		response.setDeliveryPartnerFee(order.getDeliveryPartnerFee());
		response.setToPay(order.getTotalAmount());
		response.setCreatedAt(order.getCreatedAt());
		response.setUpdatedAt(order.getUpdatedAt());

		OrderAddressResponse addressResponse = new OrderAddressResponse();
		
		addressResponse.setOrderId(address.getOrderId());
		addressResponse.setFullName(address.getFullName());
		addressResponse.setPhoneNumber(address.getPhoneNumber());
		addressResponse.setAddressLine1(address.getAddressLine1());
		addressResponse.setAddressLine2(address.getAddressLine2());
		addressResponse.setLandmark(address.getLandmark());
		addressResponse.setCity(address.getCity());
		addressResponse.setState(address.getState());
		addressResponse.setCountry(address.getCountry());
		addressResponse.setPostalCode(address.getPostalCode());
		

		response.setAddress(addressResponse);

		List<OrderItemResponse> items = new ArrayList<>();

		for (OrderItem item : orderItems) {

			OrderItemResponse itemResponse = new OrderItemResponse();

			itemResponse.setOrderItemId(item.getId());
			itemResponse.setProductId(item.getProductId());
			itemResponse.setVariantId(item.getVariantId());

			itemResponse.setProductName(item.getProductName());
			itemResponse.setVariantLabel(item.getVariantLabel());
			itemResponse.setImageUrl(item.getImageUrl());

			itemResponse.setQuantity(item.getQuantity());

			itemResponse.setPackSize(item.getPackSize());
			itemResponse.setUom(item.getUom());

			itemResponse.setUnitPrice(item.getUnitPrice());
			itemResponse.setDiscountedPrice(item.getSalePrice());

			itemResponse.setTotalAmount(item.getLineTotal());

			items.add(itemResponse);
		}

		response.setItems(items);

		return response;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.ORDER_CANCELLED_EVENT, entityType = MaithilConstants.ENTITY_ORDER, correlationIdField = "orderId", entityIdField = "orderId")
	@Override
	public OrderResponse cancelOrder(UUID orderId, String userId) throws Exception{

		Order order = orderRepository.findByIdAndUserId(orderId, UUID.fromString(userId)).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		if (MaithilConstants.ORDER_CANCELLED.equals(order.getStatus())) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS,
					MaithilConstants.ORDER_ALREADY_CANCELLED_MESSAGE);
		}

		if (MaithilConstants.ORDER_SHIPPED.equals(order.getStatus())
				|| MaithilConstants.ORDER_DELIVERED.equals(order.getStatus())) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS,
					MaithilConstants.ORDER_CANNOT_BE_CANCELLED_MESSAGE);
		}

		order.setStatus(MaithilConstants.ORDER_CANCELLED);

		Order saved = orderRepository.save(order);

		addMetadataIfAvailable(saved);

		return getOrder(orderId, userId);
	}

	@PublishMaithilEvent(eventType = MaithilConstants.ORDER_ADDRESS_UPDATED_EVENT, entityType = MaithilConstants.ENTITY_ORDER, correlationIdField = "orderId", entityIdField = "orderId")
	@Override
	public OrderResponse updateAddress(UUID orderId, String userId, PlaceOrderRequest request) throws Exception{

		Order order = orderRepository.findByIdAndUserId(orderId, UUID.fromString(userId)).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		if (MaithilConstants.ORDER_PACKED.equals(order.getStatus())
				|| MaithilConstants.ORDER_SHIPPED.equals(order.getStatus())
				|| MaithilConstants.ORDER_DELIVERED.equals(order.getStatus())
				|| MaithilConstants.ORDER_CANCELLED.equals(order.getStatus())) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS,
					MaithilConstants.ORDER_ADDRESS_UPDATE_NOT_ALLOWED);
		}

		OrderAddress address = orderAddressRepository.findByOrderId(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_ADDRESS_NOT_FOUND));

		address.setFullName(request.getFullName());
		address.setPhoneNumber(request.getPhoneNumber());

		address.setAddressLine1(request.getAddressLine1());
		address.setAddressLine2(request.getAddressLine2());
		address.setLandmark(request.getLandmark());

		address.setCity(request.getCity());
		address.setState(request.getState());
		address.setCountry(request.getCountry());
		address.setPostalCode(request.getPostalCode());

		orderAddressRepository.save(address);

		OrderAddressHistory history = new OrderAddressHistory();

		history.setId(UUID.randomUUID());

		history.setOrderId(orderId);

		history.setFullName(request.getFullName());
		history.setPhoneNumber(request.getPhoneNumber());

		history.setAddressLine1(request.getAddressLine1());
		history.setAddressLine2(request.getAddressLine2());
		history.setLandmark(request.getLandmark());

		history.setCity(request.getCity());
		history.setState(request.getState());
		history.setCountry(request.getCountry());
		history.setPostalCode(request.getPostalCode());

		history.setChangeReason(MaithilConstants.ADDRESS_UPDATED);

		history.setChangedBy(userId);

		orderAddressHistoryRepository.save(history);

		addMetadataIfAvailable(order);
		eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE",
				"ADDR-" + Instant.now().toEpochMilli());

		return getOrder(orderId, userId);
	}

	@PublishMaithilEvent(eventType = MaithilConstants.ORDER_CREATED_EVENT, entityType = MaithilConstants.ENTITY_ORDER, correlationIdField = "orderId", entityIdField = "orderId")
	@Override
	public OrderResponse placeOrder(String userId, PlaceOrderRequest request) throws Exception{

		CartResponse cart = cartClient.checkoutCart(userId).getData();

		if (cart == null || cart.getItems() == null || cart.getItems().isEmpty()) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.CART_EMPTY_MESSAGE);
		}

		if (cart.getToPay().compareTo(BigDecimal.ZERO) <= 0) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.CART_EMPTY_MESSAGE);
		}

		UUID orderId = UUID.randomUUID();

		Order order = new Order();

		order.setId(orderId);
		order.setUserId(UUID.fromString(userId));

		order.setStatus(MaithilConstants.ORDER_CREATED);
		order.setPaymentStatus(MaithilConstants.PAYMENT_PENDING);
		order.setCurrency(MaithilConstants.INR);
		order.setSubtotalAmount(cart.getItemTotalAmount());
		order.setDiscountAmount(cart.getItemTotalAmount().subtract(cart.getDiscountedItemTotalAmount()));
		order.setHandlingFee(cart.getHandlingFee());
		order.setPlatformFee(cart.getPlatformFee());
		order.setDeliveryPartnerFee(cart.getDeliveryPartnerFee());
		order.setTotalAmount(cart.getToPay());

		orderRepository.save(order);

		OrderAddress address = new OrderAddress();

		UUID addressId = UUID.randomUUID();

		address.setId(addressId);
		address.setOrderId(orderId);

		address.setFullName(request.getFullName());
		address.setPhoneNumber(request.getPhoneNumber());

		address.setAddressLine1(request.getAddressLine1());
		address.setAddressLine2(request.getAddressLine2());
		address.setLandmark(request.getLandmark());

		address.setCity(request.getCity());
		address.setState(request.getState());
		address.setCountry(request.getCountry());
		address.setPostalCode(request.getPostalCode());

		orderAddressRepository.save(address);

		OrderAddressHistory history = new OrderAddressHistory();

		history.setId(UUID.randomUUID());

		history.setOrderId(orderId);

		history.setFullName(request.getFullName());
		history.setPhoneNumber(request.getPhoneNumber());

		history.setAddressLine1(request.getAddressLine1());
		history.setAddressLine2(request.getAddressLine2());
		history.setLandmark(request.getLandmark());

		history.setCity(request.getCity());
		history.setState(request.getState());
		history.setCountry(request.getCountry());
		history.setPostalCode(request.getPostalCode());

		// history.setEffectiveFrom(Instant.now());
		history.setChangedBy(userId);
		history.setChangeReason(MaithilConstants.ADDRESS_CREATED);
		history.setEffectiveFrom(Instant.now());
		history.setEffectiveTo(null);

		orderAddressHistoryRepository.save(history);

		List<OrderItem> orderItems = new ArrayList<>();

		for (CartItemResponse item : cart.getItems()) {

			OrderItem orderItem = new OrderItem();

			orderItem.setId(UUID.randomUUID());

			orderItem.setOrderId(orderId);

			orderItem.setProductId(item.getProductId());

			orderItem.setVariantId(item.getVariantId());

			orderItem.setProductName(item.getProductName());

			orderItem.setVariantLabel(item.getVariantLabel());

			orderItem.setImageUrl(item.getImageUrl());

			orderItem.setQuantity(item.getQuantity());

			orderItem.setPackSize(item.getPackSize());

			orderItem.setUom(item.getUom());

			orderItem.setUnitPrice(item.getUnitPrice());

			orderItem.setSalePrice(item.getDiscountedPrice());

			orderItem.setLineTotal(item.getDiscountedPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
			orderItems.add(orderItem);
		}

		List<OrderItem> saved = orderItemRepository.saveAll(orderItems);

		addMetadataIfAvailable(order);

		return getOrder(orderId, userId);
	}

	@Override
	@Transactional(readOnly = true)
	public List<OrderResponse> getOrders(String userId) {

		List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(UUID.fromString(userId));

		List<OrderResponse> responses = new ArrayList<>();

		for (Order order : orders) {

			responses.add(getOrder(order.getId(), userId));
		}

		return responses;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.ORDER_STATUS_UPDATED_EVENT, entityType = MaithilConstants.ENTITY_ORDER, correlationIdField = "orderId", entityIdField = "orderId")
	@Transactional
	@Override
	public OrderResponse updateOrderStatus(UUID orderId, String status) throws Exception{

		Order order = orderRepository.findById(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		if (status == null || status.isBlank()) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.INVALID_ORDER_STATUS_MESSAGE);
		}

		if (!VALID_ORDER_STATUS.contains(status)) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.INVALID_ORDER_STATUS_MESSAGE);
		}

		order.setStatus(status);

		Order saved = orderRepository.save(order);

		// TODO Publish ORDER_STATUS_UPDATED Event

		addMetadataIfAvailable(saved);

		return getOrder(orderId, order.getUserId().toString());
	}

	@Override
	public OrderResponse getInternalOrder(UUID orderId) {

		Order order = orderRepository.findById(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		OrderAddress address = orderAddressRepository.findByOrderId(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_ADDRESS_NOT_FOUND));

		List<OrderItem> orderItems = orderItemRepository.findByOrderId(orderId);

		OrderResponse response = new OrderResponse();

		response.setOrderId(order.getId());
		response.setStatus(order.getStatus());

		response.setItemTotalAmount(order.getSubtotalAmount());
		response.setDiscountedItemTotalAmount(order.getSubtotalAmount().subtract(
				order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO));
		response.setHandlingFee(order.getHandlingFee());
		response.setPlatformFee(order.getPlatformFee());
		response.setDeliveryPartnerFee(order.getDeliveryPartnerFee());
		response.setToPay(order.getTotalAmount());
		response.setCreatedAt(order.getCreatedAt());
		response.setUpdatedAt(order.getUpdatedAt());

		OrderAddressResponse addressResponse = new OrderAddressResponse();

		addressResponse.setFullName(address.getFullName());
		addressResponse.setPhoneNumber(address.getPhoneNumber());
		addressResponse.setAddressLine1(address.getAddressLine1());
		addressResponse.setAddressLine2(address.getAddressLine2());
		addressResponse.setLandmark(address.getLandmark());
		addressResponse.setCity(address.getCity());
		addressResponse.setState(address.getState());
		addressResponse.setCountry(address.getCountry());
		addressResponse.setPostalCode(address.getPostalCode());

		response.setAddress(addressResponse);

		List<OrderItemResponse> items = new ArrayList<>();

		for (OrderItem item : orderItems) {

			OrderItemResponse itemResponse = new OrderItemResponse();

			itemResponse.setOrderItemId(item.getId());
			itemResponse.setProductId(item.getProductId());
			itemResponse.setVariantId(item.getVariantId());

			itemResponse.setProductName(item.getProductName());
			itemResponse.setVariantLabel(item.getVariantLabel());
			itemResponse.setImageUrl(item.getImageUrl());

			itemResponse.setQuantity(item.getQuantity());

			itemResponse.setPackSize(item.getPackSize());
			itemResponse.setUom(item.getUom());

			itemResponse.setUnitPrice(item.getUnitPrice());
			itemResponse.setDiscountedPrice(item.getSalePrice());

			itemResponse.setTotalAmount(item.getLineTotal());

			items.add(itemResponse);
		}

		response.setItems(items);

		return response;
	}
	private void addMetadataIfAvailable(Object anyInput) {

	    MaithilPrincipal principal = currentUserProvider.getCurrentUser();

	    if (principal == null) {
	        return;
	    }

	    if (principal.getEmail() != null && !principal.getEmail().isBlank()) {
	        eventMetadataProvider.getEventMetadata()
	                .put("email", principal.getEmail());
	    }

	    if (principal.getFullName() != null && !principal.getFullName().isBlank()) {
	        eventMetadataProvider.getEventMetadata()
	                .put("fullName", principal.getFullName());
	    }
	    
	    if (principal.getUserId() != null && !principal.getUserId().isBlank()) {
	        eventMetadataProvider.getEventMetadata()
	                .put("userId", principal.getUserId());
	    }

	    if(null != anyInput) {
	    	if (anyInput instanceof Order) {
	    		Order order = (Order) anyInput;
	    		eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE", order.getStatus());
	    		if (order.getUserId() != null) {
	    			eventMetadataProvider.getEventMetadata().put("userId", order.getUserId().toString());
	    		}
	    	}
	    }
	}

	@Override
	public List<OrderResponse> getAdminOrders(String userId) {

		List<Order> orders = orderRepository.findAll();

		List<OrderResponse> responses = new ArrayList<>();

		for (Order order : orders) {

			responses.add(getOrder(order.getId(), String.valueOf(order.getUserId())));
		}

		return responses;
	}

}