package in.maithilart.order.service.impl;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;

import feign.FeignException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.order.client.CartClient;
import in.maithilart.order.client.CouponClient;
import in.maithilart.order.client.InventoryClient;
import in.maithilart.order.client.dto.CartItemResponse;
import in.maithilart.order.client.dto.CartResponse;
import in.maithilart.order.client.dto.InventoryStockResponse;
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
import in.maithilart.order.stage.OrderStageRegistry;
import in.maithilart.order.util.OrderCurrentUserProvider;
import in.maithilart.order.util.OrderEventBridge;
import in.maithilart.order.util.OrderEventMetadataProvider;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Service
@Transactional
public class OrderService implements IOrderService {

	private static final Logger log = LoggerFactory.getLogger(OrderService.class);
	private static final long PENDING_CHECKOUT_REUSE_MINUTES = 30L;

	@PersistenceContext
	private EntityManager entityManager;

	private static final Set<Object> VALID_ORDER_STATUS = Set.of(MaithilConstants.ORDER_CREATED,
			MaithilConstants.ORDER_PAYMENT_PENDING, MaithilConstants.ORDER_CONFIRMED, MaithilConstants.ORDER_PROCESSING,
			MaithilConstants.ORDER_PACKED, MaithilConstants.ORDER_SHIPPED,
			MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT, MaithilConstants.ORDER_STATUS_OUT_FOR_DELIVERY,
			MaithilConstants.ORDER_DELIVERED, MaithilConstants.ORDER_CANCELLED, MaithilConstants.ORDER_PAYMENT_FAILED);

	private static final Map<String, Integer> ORDER_FLOW_RANK = Map.ofEntries(
			Map.entry(String.valueOf(MaithilConstants.ORDER_CREATED), 0),
			Map.entry(String.valueOf(MaithilConstants.ORDER_PAYMENT_PENDING), 0),
			Map.entry(String.valueOf(MaithilConstants.ORDER_PAYMENT_FAILED), 0),
			Map.entry(String.valueOf(MaithilConstants.ORDER_CONFIRMED), 1),
			Map.entry(String.valueOf(MaithilConstants.ORDER_PROCESSING), 2),
			Map.entry(String.valueOf(MaithilConstants.ORDER_PACKED), 3),
			Map.entry(String.valueOf(MaithilConstants.ORDER_SHIPPED), 4),
			Map.entry(String.valueOf(MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT), 5),
			Map.entry(String.valueOf(MaithilConstants.ORDER_STATUS_OUT_FOR_DELIVERY), 5),
			Map.entry(String.valueOf(MaithilConstants.ORDER_DELIVERED), 6));

	private final OrderRepository orderRepository;

	private final OrderItemRepository orderItemRepository;

	private final OrderAddressRepository orderAddressRepository;

	private final OrderAddressHistoryRepository orderAddressHistoryRepository;

	private final CartClient cartClient;

	private final InventoryClient inventoryClient;

	private final OrderEventBridge orderEventBridge;

	private final OrderEventMetadataProvider eventMetadataProvider;

	private final OrderCurrentUserProvider currentUserProvider;
	private final Executor dbReadExecutor;

	@Autowired(required = false)
	private CouponClient couponClient;

	public OrderService(OrderRepository orderRepository, OrderItemRepository orderItemRepository,
			OrderAddressRepository orderAddressRepository, OrderAddressHistoryRepository orderAddressHistoryRepository,
			CartClient cartClient, InventoryClient inventoryClient, OrderEventBridge orderEventBridge,
			OrderEventMetadataProvider eventMetadataProvider, OrderCurrentUserProvider currentUserProvider) {
		this(orderRepository, orderItemRepository, orderAddressRepository, orderAddressHistoryRepository, cartClient,
				inventoryClient, orderEventBridge, eventMetadataProvider, currentUserProvider, Runnable::run);
	}

	@Autowired
	public OrderService(OrderRepository orderRepository, OrderItemRepository orderItemRepository,
			OrderAddressRepository orderAddressRepository, OrderAddressHistoryRepository orderAddressHistoryRepository,
			CartClient cartClient, InventoryClient inventoryClient, OrderEventBridge orderEventBridge,
			OrderEventMetadataProvider eventMetadataProvider, OrderCurrentUserProvider currentUserProvider,
			@Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {

		this.orderRepository = orderRepository;
		this.orderItemRepository = orderItemRepository;
		this.orderAddressRepository = orderAddressRepository;
		this.orderAddressHistoryRepository = orderAddressHistoryRepository;
		this.cartClient = cartClient;
		this.inventoryClient = inventoryClient;
		this.orderEventBridge = orderEventBridge;
		this.eventMetadataProvider = eventMetadataProvider;
		this.currentUserProvider = currentUserProvider;
		this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
	}

	private Executor resolveReadExecutor() {
		return TransactionSynchronizationManager.isActualTransactionActive() ? Runnable::run : dbReadExecutor;
	}

	private OrderResponse buildSingleOrderResponse(Order order, boolean includeAddressOrderId) {
		Executor exec = resolveReadExecutor();
		UUID orderId = order.getId();
		var addressFuture = CompletableFuture.supplyAsync(() -> orderAddressRepository.findByOrderId(orderId)
				.orElseThrow(() -> new MaithilException(MaithilConstants.FAILED_STATUS,
						MaithilConstants.ORDER_ADDRESS_NOT_FOUND)),
				exec);
		var itemsFuture = CompletableFuture.supplyAsync(() -> orderItemRepository.findByOrderId(orderId), exec);
		try {
			CompletableFuture.allOf(addressFuture, itemsFuture).join();
		} catch (CompletionException ex) {
			if (ex.getCause() instanceof RuntimeException re) {
				throw re;
			}
			throw ex;
		}
		return buildOrderResponse(order, addressFuture.join(), itemsFuture.join(), includeAddressOrderId);
	}

	@Override
	public OrderResponse getOrder(UUID orderId, String userId) {

		Order order = orderRepository.findByIdAndUserId(orderId, UUID.fromString(userId)).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		return buildSingleOrderResponse(order, true);
	}

	private OrderResponse buildOrderResponse(Order order, OrderAddress address, List<OrderItem> orderItems,
			boolean includeAddressOrderId) {
		OrderResponse response = new OrderResponse();

		response.setOrderId(order.getId());
		response.setUserId(order.getUserId());
		response.setStatus(order.getStatus());
		response.setPaymentStatus(order.getPaymentStatus());

		response.setItemTotalAmount(order.getSubtotalAmount());
		response.setDiscountedItemTotalAmount(order.getSubtotalAmount()
				.subtract(order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO));
		response.setHandlingFee(order.getHandlingFee());
		response.setPlatformFee(order.getPlatformFee());
		response.setDeliveryPartnerFee(order.getDeliveryPartnerFee());
		response.setToPay(order.getTotalAmount());
		response.setCouponCode(order.getCouponCode());
		response.setCouponDiscount(order.getCouponDiscount());
		response.setCreatedAt(order.getCreatedAt());
		response.setUpdatedAt(order.getUpdatedAt());

		if (address != null) {
			OrderAddressResponse addressResponse = new OrderAddressResponse();
			if (includeAddressOrderId) {
				addressResponse.setOrderId(address.getOrderId());
			}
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
		}

		List<OrderItemResponse> items = new ArrayList<>();
		if (orderItems != null) {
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
		}
		response.setItems(items);
		return response;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.ORDER_CANCELLED_EVENT, entityType = MaithilConstants.ENTITY_ORDER, correlationIdField = "orderId", entityIdField = "orderId")
	@Override
	public OrderResponse cancelOrder(UUID orderId, String userId) throws Exception {

		acquireUserOrderLock(userId);

		Order order = orderRepository.findByIdAndUserId(orderId, UUID.fromString(userId)).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		if (MaithilConstants.ORDER_CANCELLED.equals(order.getStatus())) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS,
					MaithilConstants.ORDER_ALREADY_CANCELLED_MESSAGE);
		}

		if (MaithilConstants.ORDER_SHIPPED.equals(order.getStatus())
				|| MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT.equals(order.getStatus())
				|| MaithilConstants.ORDER_STATUS_OUT_FOR_DELIVERY.equals(order.getStatus())
				|| MaithilConstants.ORDER_DELIVERED.equals(order.getStatus())) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS,
					MaithilConstants.ORDER_CANNOT_BE_CANCELLED_MESSAGE);
		}

		order.setStatus(MaithilConstants.ORDER_CANCELLED);

		Order saved = orderRepository.save(order);

		OrderResponse cancelledResponse = getOrder(orderId, userId);
		releaseOrderInventorySafely(orderId, cancelledResponse.getItems());

		addMetadataIfAvailable(saved);

		return cancelledResponse;
	}

	@PublishMaithilEvent(eventType = MaithilConstants.ORDER_ADDRESS_UPDATED_EVENT, entityType = MaithilConstants.ENTITY_ORDER, correlationIdField = "orderId", entityIdField = "orderId")
	@Override
	public OrderResponse updateAddress(UUID orderId, String userId, PlaceOrderRequest request) throws Exception {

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

		history.setOrderAddressId(address.getId());

		history.setChangeReason(MaithilConstants.ADDRESS_UPDATED);

		history.setChangedBy(userId);

		Instant now = Instant.now();
		orderAddressHistoryRepository.findByOrderIdAndEffectiveToIsNull(orderId).ifPresent(prev -> {
			prev.setEffectiveTo(now);
			orderAddressHistoryRepository.save(prev);
		});

		history.setEffectiveFrom(now);

		orderAddressHistoryRepository.save(history);

		addMetadataIfAvailable(order);
		eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE", "ADDR-" + Instant.now().toEpochMilli());

		return getOrder(orderId, userId);
	}

	@Override
	@Transactional(readOnly = true)
	public OrderResponse getActivePendingOrder(String userId) {
		UUID userUuid = UUID.fromString(userId);
		List<Order> candidates = orderRepository.findByUserIdAndStatusInOrderByCreatedAtDesc(userUuid,
				List.of(MaithilConstants.ORDER_PAYMENT_PENDING, MaithilConstants.ORDER_CREATED));
		if (candidates == null || candidates.isEmpty()) {
			return null;
		}
		CartResponse cart = null;
		try {
			cart = cartClient.checkoutCart(userId).getData();
		} catch (Exception ex) {
			log.debug("Could not fetch cart while checking active pending order for userId={}: {}", userId,
					ex.getMessage());
		}
		Instant cutoff = Instant.now().minus(PENDING_CHECKOUT_REUSE_MINUTES, ChronoUnit.MINUTES);
		for (Order candidate : candidates) {
			if (!isEligibleForReuse(candidate, cutoff)) {
				continue;
			}
			if (cart != null && cart.getItems() != null && !cart.getItems().isEmpty()
					&& !matchesCart(candidate, cart)) {
				continue;
			}
			return getOrder(candidate.getId(), userId);
		}
		return null;
	}

	@Override
	public OrderResponse placeOrder(String userId, PlaceOrderRequest request) throws Exception {

		acquireUserOrderLock(userId);

		CartResponse cart = cartClient.checkoutCart(userId).getData();

		if (cart == null || cart.getItems() == null || cart.getItems().isEmpty()) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.CART_EMPTY_MESSAGE);
		}

		if (cart.getToPay().compareTo(BigDecimal.ZERO) <= 0) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.CART_EMPTY_MESSAGE);
		}

		UUID userUuid = UUID.fromString(userId);
		Instant reuseCutoff = Instant.now().minus(PENDING_CHECKOUT_REUSE_MINUTES, ChronoUnit.MINUTES);
		List<Order> openPendingOrders = orderRepository.findByUserIdAndStatusInOrderByCreatedAtDesc(userUuid,
				List.of(MaithilConstants.ORDER_PAYMENT_PENDING, MaithilConstants.ORDER_CREATED));

		Order matchingPendingOrder = findMatchingPendingOrder(openPendingOrders, request.getPendingOrderId(), cart,
				reuseCutoff);
		if (matchingPendingOrder != null) {
			syncPendingOrderAddressIfChanged(matchingPendingOrder.getId(), userId, request);
			if (!MaithilConstants.ORDER_PAYMENT_PENDING.equals(matchingPendingOrder.getStatus())
					|| !MaithilConstants.PAYMENT_PENDING.equals(matchingPendingOrder.getPaymentStatus())) {
				matchingPendingOrder.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
				matchingPendingOrder.setPaymentStatus(MaithilConstants.PAYMENT_PENDING);
				orderRepository.save(matchingPendingOrder);
			}
			cancelStalePendingOrdersExcept(openPendingOrders, matchingPendingOrder.getId());
			return getOrder(matchingPendingOrder.getId(), userId);
		}

		// Validate available stock (including any units temporarily held by this user's
		// own stale pending orders)
		validateStockBeforeOrder(cart, openPendingOrders);

		// Cancel any outdated unpaid pending orders so old stock reservations are
		// released cleanly
		cancelStalePendingOrdersExcept(openPendingOrders, null);

		UUID orderId = UUID.randomUUID();

		Order order = new Order();

		order.setId(orderId);
		order.setUserId(userUuid);

		order.setStatus(MaithilConstants.ORDER_PAYMENT_PENDING);
		order.setPaymentStatus(MaithilConstants.PAYMENT_PENDING);
		order.setCurrency(MaithilConstants.INR);
		order.setSubtotalAmount(cart.getItemTotalAmount());
		order.setDiscountAmount(cart.getItemTotalAmount().subtract(cart.getDiscountedItemTotalAmount()));
		order.setHandlingFee(cart.getHandlingFee());
		order.setPlatformFee(cart.getPlatformFee());
		order.setDeliveryPartnerFee(cart.getDeliveryPartnerFee());

		BigDecimal finalToPay = cart.getToPay();
		if (request.getCouponCode() != null && !request.getCouponCode().isBlank() && couponClient != null) {
			String normalizedCode = request.getCouponCode().trim().toUpperCase();
			try {
				MaithilResponse<Map<String, Object>> couponResp = couponClient.redeemCoupon(Map.of(
						"code", normalizedCode,
						"orderAmount", cart.getDiscountedItemTotalAmount() != null ? cart.getDiscountedItemTotalAmount() : cart.getToPay(),
						"userId", userId,
						"orderId", orderId.toString()
				));
				if (couponResp != null && couponResp.getData() != null && couponResp.getData().get("discountAmount") != null) {
					BigDecimal couponDiscount = new BigDecimal(String.valueOf(couponResp.getData().get("discountAmount")));
					if (couponDiscount.compareTo(BigDecimal.ZERO) > 0) {
						order.setCouponCode(normalizedCode);
						order.setCouponDiscount(couponDiscount);
						finalToPay = finalToPay.subtract(couponDiscount).max(BigDecimal.ZERO);
					}
				}
			} catch (FeignException ex) {
				throw new MaithilException(MaithilConstants.INVALID_DATA, "Invalid or expired coupon: " + normalizedCode);
			}
		}
		order.setTotalAmount(finalToPay);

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

		orderItemRepository.saveAll(orderItems);

		OrderResponse createdResponse = buildOrderResponse(order, address, orderItems, true);
		reserveOrderInventoryOrFail(orderId, createdResponse.getItems());
		try {
			orderEventBridge.publishOrderCreated(createdResponse, order, buildPrincipalMetadata());
		} catch (RuntimeException ex) {
			releaseOrderInventorySafely(orderId, createdResponse.getItems());
			throw ex;
		}

		return createdResponse;
	}

	private void acquireUserOrderLock(String userId) {
		if (entityManager == null || userId == null) {
			return;
		}
		try {
			entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
					.setParameter("lockKey", "order:" + userId).getSingleResult();
		} catch (Exception ex) {
			log.debug("Advisory order lock skipped: {}", ex.getMessage());
		}
	}

	private boolean isEligibleForReuse(Order candidate, Instant reuseCutoff) {
		if (candidate == null || candidate.getCreatedAt() == null || candidate.getCreatedAt().isBefore(reuseCutoff)) {
			return false;
		}
		String payStatus = candidate.getPaymentStatus();
		return MaithilConstants.PAYMENT_PENDING.equalsIgnoreCase(payStatus)
				|| MaithilConstants.PAYMENT_FAILED.equalsIgnoreCase(payStatus)
				|| MaithilConstants.ORDER_PAYMENT_FAILED.equalsIgnoreCase(payStatus);
	}

	private Order findMatchingPendingOrder(List<Order> candidates, UUID preferredOrderId, CartResponse cart,
			Instant reuseCutoff) {
		if (candidates == null || candidates.isEmpty()) {
			return null;
		}
		if (preferredOrderId != null) {
			for (Order candidate : candidates) {
				if (preferredOrderId.equals(candidate.getId()) && isEligibleForReuse(candidate, reuseCutoff)
						&& matchesCart(candidate, cart)) {
					return candidate;
				}
			}
		}
		for (Order candidate : candidates) {
			if (isEligibleForReuse(candidate, reuseCutoff) && matchesCart(candidate, cart)) {
				return candidate;
			}
		}
		return null;
	}

	private boolean matchesCart(Order order, CartResponse cart) {
		if (order.getTotalAmount() == null || cart.getToPay() == null
				|| order.getTotalAmount().compareTo(cart.getToPay()) != 0) {
			return false;
		}
		List<OrderItem> existingItems = orderItemRepository.findByOrderId(order.getId());
		Map<UUID, Integer> orderQtyByVariant = new HashMap<>();
		for (OrderItem item : existingItems) {
			if (item.getVariantId() != null) {
				orderQtyByVariant.merge(item.getVariantId(), item.getQuantity() != null ? item.getQuantity() : 0,
						Integer::sum);
			}
		}
		Map<UUID, Integer> cartQtyByVariant = new HashMap<>();
		for (CartItemResponse item : cart.getItems()) {
			if (item.getVariantId() != null) {
				cartQtyByVariant.merge(item.getVariantId(), item.getQuantity() != null ? item.getQuantity() : 0,
						Integer::sum);
			}
		}
		return Objects.equals(orderQtyByVariant, cartQtyByVariant);
	}

	private void syncPendingOrderAddressIfChanged(UUID orderId, String userId, PlaceOrderRequest request) {
		OrderAddress address = orderAddressRepository.findByOrderId(orderId).orElse(null);
		if (address == null) {
			return;
		}
		boolean unchanged = Objects.equals(address.getFullName(), request.getFullName())
				&& Objects.equals(address.getPhoneNumber(), request.getPhoneNumber())
				&& Objects.equals(address.getAddressLine1(), request.getAddressLine1())
				&& Objects.equals(address.getAddressLine2(), request.getAddressLine2())
				&& Objects.equals(address.getLandmark(), request.getLandmark())
				&& Objects.equals(address.getCity(), request.getCity())
				&& Objects.equals(address.getState(), request.getState())
				&& Objects.equals(address.getCountry(), request.getCountry())
				&& Objects.equals(address.getPostalCode(), request.getPostalCode());
		if (unchanged) {
			return;
		}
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
		history.setChangedBy(userId);
		history.setChangeReason(MaithilConstants.ADDRESS_UPDATED);
		history.setEffectiveFrom(Instant.now());
		orderAddressHistoryRepository.save(history);
	}

	private void cancelStalePendingOrdersExcept(List<Order> pendingOrders, UUID keepOrderId) {
		if (pendingOrders == null || pendingOrders.isEmpty()) {
			return;
		}
		for (Order stale : pendingOrders) {
			if (keepOrderId != null && keepOrderId.equals(stale.getId())) {
				continue;
			}
			String payStatus = stale.getPaymentStatus();
			if (MaithilConstants.PAYMENT_SUCCESS.equalsIgnoreCase(payStatus)) {
				continue;
			}
			stale.setStatus(MaithilConstants.ORDER_CANCELLED);
			stale.setPaymentStatus(MaithilConstants.ORDER_PAYMENT_FAILED);
			orderRepository.save(stale);
			releaseOrderInventorySafely(stale.getId(), Collections.emptyList());
			orderEventBridge.publishOrderCancelled(stale, "Replaced by updated cart checkout");
		}
	}

	private void reserveOrderInventoryOrFail(UUID orderId, List<OrderItemResponse> items) {
		if (orderId == null || items == null || items.isEmpty()) {
			return;
		}
		try {
			inventoryClient.reserveOrder(orderId, items);
		} catch (FeignException ex) {
			if (ex.status() >= 400 && ex.status() < 500) {
				throw new MaithilException(MaithilConstants.FAILED_STATUS, "Insufficient stock to reserve order items");
			}
			log.warn("Synchronous inventory reserve skipped (inventory unavailable) for orderId={}: {}", orderId,
					ex.getMessage());
		} catch (Exception ex) {
			log.warn("Synchronous inventory reserve skipped for orderId={}: {}", orderId, ex.getMessage());
		}
	}

	private void releaseOrderInventorySafely(UUID orderId, List<OrderItemResponse> items) {
		if (orderId == null) {
			return;
		}
		try {
			inventoryClient.releaseOrder(orderId, items != null ? items : Collections.emptyList());
		} catch (Exception ex) {
			log.warn("Synchronous inventory release failed for orderId={} (async EventBus will retry): {}", orderId,
					ex.getMessage());
		}
	}

	private void validateStockBeforeOrder(CartResponse cart, List<Order> ownPendingOrdersToCancel) {
		try {
			List<UUID> variantIds = cart.getItems().stream().map(CartItemResponse::getVariantId)
					.filter(Objects::nonNull).distinct().toList();
			if (variantIds.isEmpty()) {
				return;
			}
			MaithilResponse<List<InventoryStockResponse>> stockResp = inventoryClient.getBulkStocks(variantIds);
			if (stockResp == null || stockResp.getData() == null || stockResp.getData().isEmpty()) {
				return;
			}
			Map<UUID, Integer> ownHeldQty = new HashMap<>();
			if (ownPendingOrdersToCancel != null) {
				for (Order stale : ownPendingOrdersToCancel) {
					if (MaithilConstants.PAYMENT_SUCCESS.equalsIgnoreCase(stale.getPaymentStatus())) {
						continue;
					}
					for (OrderItem item : orderItemRepository.findByOrderId(stale.getId())) {
						if (item.getVariantId() != null && item.getQuantity() != null) {
							ownHeldQty.merge(item.getVariantId(), item.getQuantity(), Integer::sum);
						}
					}
				}
			}
			Map<UUID, Integer> availableByVariant = new HashMap<>();
			for (InventoryStockResponse s : stockResp.getData()) {
				if (s.getVariantId() != null && s.getAvailableQuantity() != null) {
					availableByVariant.put(s.getVariantId(), s.getAvailableQuantity());
				}
			}
			for (CartItemResponse item : cart.getItems()) {
				UUID vid = item.getVariantId();
				if (vid == null || !availableByVariant.containsKey(vid)) {
					continue;
				}
				int effectiveAvailable = availableByVariant.get(vid) + ownHeldQty.getOrDefault(vid, 0);
				int requested = item.getQuantity() != null ? item.getQuantity() : 0;
				if (effectiveAvailable < requested) {
					throw new MaithilException(MaithilConstants.FAILED_STATUS, "Insufficient stock for "
							+ item.getProductName() + " (available: " + Math.max(0, effectiveAvailable) + ")");
				}
			}
		} catch (MaithilException ex) {
			throw ex;
		} catch (Exception ex) {
			log.warn("Synchronous stock pre-check skipped due to inventory lookup error: {}", ex.getMessage());
		}
	}

	private Map<String, Object> buildPrincipalMetadata() {
		Map<String, Object> meta = new HashMap<>();
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		if (principal != null) {
			if (principal.getEmail() != null && !principal.getEmail().isBlank()) {
				meta.put("email", principal.getEmail());
			}
			if (principal.getFullName() != null && !principal.getFullName().isBlank()) {
				meta.put("fullName", principal.getFullName());
			}
			if (principal.getUserId() != null && !principal.getUserId().isBlank()) {
				meta.put("userId", principal.getUserId());
			}
		}
		return meta;
	}

	@Override
	public List<OrderResponse> getOrders(String userId) {
		List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(UUID.fromString(userId));
		return buildBulkOrderResponses(orders);
	}

	private List<OrderResponse> buildBulkOrderResponses(List<Order> orders) {
		if (orders == null || orders.isEmpty()) {
			return Collections.emptyList();
		}

		List<UUID> orderIds = orders.stream().map(Order::getId).toList();
		Executor exec = resolveReadExecutor();
		var addressFuture = CompletableFuture
				.supplyAsync(
						() -> orderAddressRepository.findByOrderIdIn(orderIds).stream()
								.collect(Collectors.toMap(OrderAddress::getOrderId, Function.identity(), (a, b) -> a)),
						exec);
		var itemsFuture = CompletableFuture
				.supplyAsync(() -> orderItemRepository.findByOrderIdInOrderByCreatedAtAsc(orderIds).stream()
						.collect(Collectors.groupingBy(OrderItem::getOrderId)), exec);
		CompletableFuture.allOf(addressFuture, itemsFuture).join();

		Map<UUID, OrderAddress> addressMap = addressFuture.join();
		Map<UUID, List<OrderItem>> itemsByOrder = itemsFuture.join();

		List<OrderResponse> responses = new ArrayList<>(orders.size());
		for (Order order : orders) {
			responses.add(buildOrderResponse(order, addressMap.get(order.getId()),
					itemsByOrder.getOrDefault(order.getId(), Collections.emptyList()), true));
		}
		return responses;
	}

	@Transactional
	@Override
	public OrderResponse updateOrderStatus(UUID orderId, String status) throws Exception {
		return updateOrderStatus(orderId, status, null);
	}

	@Transactional
	@Override
	public OrderResponse updateOrderStatus(UUID orderId, String status, String paymentStatus) throws Exception {

		Order order = orderRepository.findLockedById(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		if (status == null || status.isBlank() || !OrderStageRegistry.isValidStatus(status)) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.INVALID_ORDER_STATUS_MESSAGE);
		}
		String canonicalStatus = OrderStageRegistry.normalize(status);

		boolean statusChanged = !Objects.equals(order.getStatus(), canonicalStatus);
		if (statusChanged) {
			if (MaithilConstants.ORDER_DELIVERED.equals(OrderStageRegistry.normalize(order.getStatus()))) {
				throw new MaithilException(MaithilConstants.FAILED_STATUS,
						"Delivered orders cannot transition to " + canonicalStatus);
			}
			if (MaithilConstants.ORDER_CANCELLED.equals(OrderStageRegistry.normalize(order.getStatus()))
					&& !MaithilConstants.ORDER_PAYMENT_FAILED.equals(canonicalStatus)) {
				throw new MaithilException(MaithilConstants.FAILED_STATUS,
						"Cancelled orders cannot reopen to " + canonicalStatus);
			}
			Integer currentRank = OrderStageRegistry.getRank(order.getStatus());
			Integer nextRank = OrderStageRegistry.getRank(canonicalStatus);
			if (currentRank != null && nextRank != null && nextRank < currentRank) {
				throw new MaithilException(MaithilConstants.FAILED_STATUS,
						"Order cannot move backward from " + order.getStatus() + " to " + canonicalStatus);
			}
		}

		boolean paymentChanged = paymentStatus != null && !paymentStatus.isBlank()
				&& !Objects.equals(order.getPaymentStatus(), paymentStatus);

		if (!statusChanged && !paymentChanged) {
			return getOrder(orderId, order.getUserId().toString());
		}

		order.setStatus(canonicalStatus);
		if (paymentChanged) {
			order.setPaymentStatus(paymentStatus);
		}

		Order saved = orderRepository.save(order);
		OrderResponse updatedResponse = getOrder(orderId, saved.getUserId().toString());

		if (statusChanged && MaithilConstants.ORDER_CANCELLED.equals(canonicalStatus)) {
			releaseOrderInventorySafely(orderId, updatedResponse.getItems());
		}

		if (statusChanged) {
			orderEventBridge.publishOrderStatusUpdated(updatedResponse, saved, buildPrincipalMetadata());
		}

		return updatedResponse;
	}

	@Override
	public OrderResponse getAdminOrder(UUID orderId) {
		Order order = orderRepository.findById(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		return buildSingleOrderResponse(order, true);
	}

	@Override
	public OrderResponse getInternalOrder(UUID orderId) {

		Order order = orderRepository.findById(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND));

		return buildSingleOrderResponse(order, false);
	}

	private void addMetadataIfAvailable(Object anyInput) {

		if (anyInput instanceof Order order) {
			eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE", order.getStatus());
			if (order.getUserId() != null) {
				eventMetadataProvider.getEventMetadata().put("userId", order.getUserId().toString());
			}
		}

		MaithilPrincipal principal = currentUserProvider.getCurrentUser();

		if (principal == null) {
			return;
		}

		if (principal.getEmail() != null && !principal.getEmail().isBlank()) {
			eventMetadataProvider.getEventMetadata().put("email", principal.getEmail());
		}

		if (principal.getFullName() != null && !principal.getFullName().isBlank()) {
			eventMetadataProvider.getEventMetadata().put("fullName", principal.getFullName());
		}

		if (principal.getUserId() != null && !principal.getUserId().isBlank()) {
			eventMetadataProvider.getEventMetadata().put("userId", principal.getUserId());
		}
	}

	@Override
	public List<OrderResponse> getAdminOrders(String userId) {
		List<Order> orders = orderRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
		return buildBulkOrderResponses(orders);
	}

}