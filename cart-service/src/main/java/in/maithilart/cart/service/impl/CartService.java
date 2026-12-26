package in.maithilart.cart.service.impl;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import in.maithilart.cart.client.ProductClient;
import in.maithilart.cart.client.dto.ProductResponse;
import in.maithilart.cart.client.dto.ProductVariantResponse;
import in.maithilart.cart.dto.AddCartItemRequest;
import in.maithilart.cart.dto.CartItemResponse;
import in.maithilart.cart.dto.CartResponse;
import in.maithilart.cart.dto.UpdateCartItemRequest;
import in.maithilart.cart.entity.Cart;
import in.maithilart.cart.entity.CartItem;
import in.maithilart.cart.repository.CartItemRepository;
import in.maithilart.cart.repository.CartRepository;
import in.maithilart.cart.service.ICartService;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

@Service
public class CartService implements ICartService {

	private static final Logger log = LoggerFactory.getLogger(CartService.class);

	private final CartRepository cartRepository;
	private final CartItemRepository cartItemRepository;
	private final ProductClient productClient;

	@PersistenceContext
	private EntityManager entityManager;

	public CartService(CartRepository cartRepository, CartItemRepository cartItemRepository,
			ProductClient productClient) {
		this.cartRepository = cartRepository;
		this.cartItemRepository = cartItemRepository;
		this.productClient = productClient;
	}

	private void acquireUserCartLock(String userId) {
		if (entityManager == null || userId == null) {
			return;
		}
		try {
			entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
					.setParameter("lockKey", "cart:" + userId)
					.getSingleResult();
		} catch (Exception ex) {
			log.debug("Advisory cart lock skipped: {}", ex.getMessage());
		}
	}

	private CartResponse emptyCartResponse(UUID cartId, String status) {
		CartResponse response = new CartResponse();
		response.setCartId(cartId);
		response.setStatus(status != null ? status : MaithilConstants.CART_STATUS_ACTIVE);
		response.setItems(Collections.emptyList());
		response.setItemTotalAmount(BigDecimal.ZERO);
		response.setDiscountedItemTotalAmount(BigDecimal.ZERO);
		response.setHandlingFee(BigDecimal.ZERO);
		response.setPlatformFee(BigDecimal.ZERO);
		response.setDeliveryPartnerFee(BigDecimal.ZERO);
		response.setToPay(BigDecimal.ZERO);
		return response;
	}

	@Transactional
	@Override
	public CartResponse getCart(String userId) {

		Optional<Cart> cartOpt = findActiveOrAbandonedCart(UUID.fromString(userId), true);
		if (cartOpt.isEmpty()) {
			return emptyCartResponse(null, MaithilConstants.CART_STATUS_ACTIVE);
		}
		Cart cart = cartOpt.get();

		List<CartItem> items = cartItemRepository.findByCartIdOrderByCreatedAtAsc(cart.getCartId());

		CartResponse response = emptyCartResponse(cart.getCartId(), cart.getStatus());

		if (items.isEmpty()) {
			return response;
		}

		List<UUID> productIds = items.stream().map(CartItem::getProductId).distinct().toList();

		List<ProductResponse> products = productClient.getProducts(productIds);

		Map<UUID, ProductResponse> productMap = products.stream()
				.collect(Collectors.toMap(ProductResponse::getId, Function.identity()));

		List<CartItemResponse> itemResponses = new ArrayList<>();

		BigDecimal itemTotal = BigDecimal.ZERO;

		BigDecimal discountedTotal = BigDecimal.ZERO;

		log.debug("Cart Items Count = {}", items.size());

		for (CartItem cartItem : items) {

			log.debug("{} -> {}", cartItem.getCartItemId(), cartItem.getQuantity());

			ProductResponse product = productMap.get(cartItem.getProductId());

			if (product == null || !product.isActive() || product.getVariants() == null) {
				continue;
			}

			ProductVariantResponse variant = product.getVariants().stream()
					.filter(v -> v != null && cartItem.getVariantId().equals(v.getId()))
					.findFirst()
					.orElse(null);
			if (variant == null) {
				continue;
			}

			CartItemResponse itemResponse = new CartItemResponse();

			itemResponse.setProductName(product.getName());

			itemResponse.setImageUrl(product.getImageUrl());

			if (variant.getVariantAttributes() != null) {
				itemResponse.setVariantLabel(variant.getVariantAttributes().values().stream().map(String::valueOf)
						.collect(Collectors.joining(" / ")));
			}

			itemResponse.setCartItemId(cartItem.getCartItemId());

			itemResponse.setProductId(cartItem.getProductId());

			itemResponse.setVariantId(cartItem.getVariantId());

			itemResponse.setQuantity(cartItem.getQuantity());

			BigDecimal listPrice = variant.getPrice() != null ? variant.getPrice()
					: (variant.getSalePrice() != null ? variant.getSalePrice() : BigDecimal.ZERO);
			BigDecimal effectiveSalePrice = variant.getSalePrice() != null ? variant.getSalePrice() : listPrice;

			itemResponse.setUnitPrice(effectiveSalePrice);

			itemResponse.setDiscountedPrice(effectiveSalePrice);

			BigDecimal value = listPrice.multiply(BigDecimal.valueOf(cartItem.getQuantity()));

			BigDecimal discountedValue = effectiveSalePrice.multiply(BigDecimal.valueOf(cartItem.getQuantity()));

			itemResponse.setValue(value);

			Map<String, Object> attrs = variant.getVariantAttributes();

			if (attrs != null) {

				Object packSize = attrs.get("packSize");

				Object uom = attrs.get("uom");

				if (packSize != null) {

					itemResponse.setPackSize(new BigDecimal(packSize.toString()));
				}

				if (uom != null) {

					itemResponse.setUom(uom.toString());
				}
			}

			itemTotal = itemTotal.add(value);

			discountedTotal = discountedTotal.add(discountedValue);

			itemResponses.add(itemResponse);
		}

		if (itemResponses.isEmpty()) {
			return response;
		}

		BigDecimal handlingFee = BigDecimal.valueOf(20);

		BigDecimal platformFee = BigDecimal.valueOf(5);

		BigDecimal deliveryFee = BigDecimal.valueOf(40);

		BigDecimal toPay = discountedTotal.add(handlingFee).add(platformFee).add(deliveryFee);

		response.setItems(itemResponses);

		response.setItemTotalAmount(itemTotal);

		response.setDiscountedItemTotalAmount(discountedTotal);

		response.setHandlingFee(handlingFee);

		response.setPlatformFee(platformFee);

		response.setDeliveryPartnerFee(deliveryFee);

		response.setToPay(toPay);

		return response;
	}

	private CartItem loadOwnedCartItem(UUID cartItemId, String userId) {
		if (cartItemId == null) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "cartItemId is required");
		}
		UUID uid = UUID.fromString(userId);
		findActiveOrAbandonedCart(uid, true);
		return cartItemRepository.findOwnedCartItem(cartItemId, uid, MaithilConstants.CART_STATUS_ACTIVE)
				.orElseThrow(() -> {
					if (cartItemRepository.existsById(cartItemId)) {
						return new MaithilException(MaithilConstants.FORBIDDEN,
								"You are not authorized to modify this cart item");
					}
					return new MaithilException(MaithilConstants.CART_ITEM_NOT_FOUND,
							MaithilConstants.CART_ITEM_FETCH_FAIL_MESSAGE);
				});
	}

	private Optional<Cart> findActiveOrAbandonedCart(UUID uid, boolean reactivateIfAbandoned) {
		Optional<Cart> cartOpt = cartRepository.findFirstByUserIdAndStatusInOrderByUpdatedAtDesc(
				uid, List.of(MaithilConstants.CART_STATUS_ACTIVE, MaithilConstants.CART_STATUS_ABANDONED));
		if (cartOpt.isPresent() && reactivateIfAbandoned
				&& MaithilConstants.CART_STATUS_ABANDONED.equalsIgnoreCase(cartOpt.get().getStatus())) {
			Cart abandoned = cartOpt.get();
			abandoned.setStatus(MaithilConstants.CART_STATUS_ACTIVE);
			return Optional.of(cartRepository.save(abandoned));
		}
		return cartOpt;
	}

	@Transactional
	@Override
	public CartResponse updateCart(UpdateCartItemRequest request, String userId) {

		if (null == request) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ITEM_UPDATE_FAIL_MESSAGE);
		}

		String method = request.getMethod();

		if (null == method || method.isBlank()) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ITEM_UPDATE_FAIL_MESSAGE);
		}

		String normalizedMethod = method.trim().toUpperCase(java.util.Locale.ROOT);
		if ("INCREASE".equals(normalizedMethod) || "INCREASE_ITEM".equals(normalizedMethod)) {
			normalizedMethod = MaithilConstants.CART_INCREASE_ITEM;
		} else if ("DECREASE".equals(normalizedMethod) || "DECREASE_ITEM".equals(normalizedMethod)) {
			normalizedMethod = MaithilConstants.CART_DECREASE_ITEM;
		}

		acquireUserCartLock(userId);

		if (MaithilConstants.CART_INCREASE_ITEM.equals(normalizedMethod)) {
			return increaseCartQuantity(request, userId);
		}
		if (MaithilConstants.CART_DECREASE_ITEM.equals(normalizedMethod)) {
			return decreaseCartQuantity(request, userId);
		}
		throw new MaithilException(MaithilConstants.INVALID_REQUEST,
				"Unsupported cart update method: " + method);
	}

	private CartResponse decreaseCartQuantity(UpdateCartItemRequest request, String userId) {

		CartItem item = loadOwnedCartItem(request.getCartItemId(), userId);

		if (item.getQuantity() <= 1) {

			cartItemRepository.delete(item);

		} else {

			item.setQuantity(item.getQuantity() - 1);

			cartItemRepository.save(item);
		}

		return getCart(userId);
	}

	private void validateProductVariantStock(UUID productId, UUID variantId, int desiredQuantity) {
		if (variantId == null) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "variantId is required");
		}
		if (desiredQuantity < 1 || desiredQuantity > 100) {
			throw new MaithilException(MaithilConstants.INVALID_QUANTITY,
					"Quantity must be between 1 and 100 per cart line item");
		}
		List<ProductResponse> products = productClient.getProducts(Collections.singletonList(productId));
		ProductResponse product = products == null ? null
				: products.stream()
						.filter(p -> p != null && productId.equals(p.getId()))
						.findFirst()
						.orElse(null);
		if (product == null || !product.isActive() || product.getVariants() == null) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "Product is unavailable or inactive");
		}
		ProductVariantResponse variant = product.getVariants().stream()
				.filter(v -> v != null && variantId.equals(v.getId()))
				.findFirst()
				.orElse(null);
		if (variant == null || !variant.isActive()) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "Selected product variant is unavailable");
		}
		Integer availableStock = variant.getStockQuantity();
		if (availableStock != null && desiredQuantity > availableStock) {
			if (availableStock <= 0) {
				throw new MaithilException(MaithilConstants.INVALID_QUANTITY, "Product variant is currently out of stock");
			}
			throw new MaithilException(MaithilConstants.INVALID_QUANTITY,
					"Only " + availableStock + " unit(s) available in stock");
		}
	}

	private CartResponse increaseCartQuantity(UpdateCartItemRequest request, String userId) {

		CartItem item = loadOwnedCartItem(request.getCartItemId(), userId);
		int desiredQuantity = item.getQuantity() + 1;
		validateProductVariantStock(item.getProductId(), item.getVariantId(), desiredQuantity);

		item.setQuantity(desiredQuantity);

		cartItemRepository.save(item);

		return getCart(userId);
	}

	@Transactional
	@Override
	public CartResponse clearCart(String userId) {
		return clearCartBefore(userId, null);
	}

	@Transactional
	@Override
	public CartResponse clearCartBefore(String userId, Instant cutoff) {

		acquireUserCartLock(userId);

		Optional<Cart> cartOpt = findActiveOrAbandonedCart(UUID.fromString(userId), true);
		if (cartOpt.isEmpty()) {
			return emptyCartResponse(null, MaithilConstants.CART_STATUS_ACTIVE);
		}

		UUID cartId = cartOpt.get().getCartId();
		if (cutoff == null) {
			cartItemRepository.deleteByCartId(cartId);
		} else {
			cartItemRepository.deleteByCartIdBefore(cartId, cutoff);
		}

		return getCart(userId);
	}

	@Transactional
	@Override
	public CartResponse deleteItem(UpdateCartItemRequest request, String userId) {

		if (request == null) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "cartItemId is required");
		}

		acquireUserCartLock(userId);

		CartItem item = loadOwnedCartItem(request.getCartItemId(), userId);

		cartItemRepository.delete(item);

		return getCart(userId);
	}

	@Transactional
	@Override
	public CartResponse addToCart(AddCartItemRequest request, String userId) {

		if (request == null || request.getProductId() == null) {
			throw new MaithilException(MaithilConstants.INVALID_DATA, "productId is required");
		}
		if (request.getQuantity() == null || request.getQuantity() < 1) {
			throw new MaithilException(MaithilConstants.INVALID_QUANTITY, "Quantity must be at least 1");
		}

		acquireUserCartLock(userId);

		Cart cart = findActiveOrAbandonedCart(UUID.fromString(userId), true)
				.orElseGet(() -> createCart(userId));

		Optional<CartItem> existingItem = cartItemRepository.findByCartIdAndProductIdAndVariantIdOrderByCreatedAtAsc(
				cart.getCartId(), request.getProductId(), request.getVariantId());

		int desiredQuantity = existingItem.map(ci -> ci.getQuantity() + request.getQuantity())
				.orElse(request.getQuantity());
		validateProductVariantStock(request.getProductId(), request.getVariantId(), desiredQuantity);

		if (existingItem.isPresent()) {

			CartItem item = existingItem.get();

			item.setQuantity(desiredQuantity);

			cartItemRepository.save(item);

		} else {

			CartItem item = new CartItem();

			item.setCartId(cart.getCartId());
			item.setProductId(request.getProductId());

			item.setVariantId(request.getVariantId());

			item.setQuantity(request.getQuantity());

			cartItemRepository.save(item);
		}

		return getCart(userId);
	}

	private Cart createCart(String userId) {

		Cart cart = new Cart();

		cart.setUserId(UUID.fromString(userId));
		cart.setStatus(MaithilConstants.CART_STATUS_ACTIVE);

		return cartRepository.save(cart);
	}

}
