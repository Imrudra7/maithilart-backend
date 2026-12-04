package in.maithilart.payment.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.math.BigDecimal;
import java.util.UUID;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONObject;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;

import in.maithilart.common.annotation.PublishMaithilEvent;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.CurrentUserProvider;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.payment.client.CartClient;
import in.maithilart.payment.client.OrderClient;
import in.maithilart.payment.client.dto.OrderResponse;
import in.maithilart.payment.dto.CreatePaymentRequest;
import in.maithilart.payment.dto.PaymentResponse;
import in.maithilart.payment.dto.RazorpayWebhookRequest;
import in.maithilart.payment.dto.UPIPaymentResponse;
import in.maithilart.payment.dto.VerifyPaymentRequest;
import in.maithilart.payment.entity.PaymentTransaction;
import in.maithilart.payment.repository.PaymentTransactionRepository;
import in.maithilart.payment.service.IPaymentService;
import in.maithilart.payment.util.PaymentEventBridge;
import in.maithilart.payment.util.PaymentEventMetadataProvider;
import in.maithilart.payment.util.RazorpayKeyProvider;

@Service
@Transactional
public class PaymentService implements IPaymentService {
	
	@Value("${upi.gateway.webhook.live-secret}")
	private String gatewayLiveWebhookSecret;

	@Value("${upi.gateway.webhook.sandbox-secret}")
	private String gatewaySandboxWebhookSecret;

	private final PaymentTransactionRepository paymentTransactionRepository;

	private final OrderClient orderClient;

	private final CartClient cartClient;

	private final RazorpayClient razorpayClient;

	private final RazorpayKeyProvider razorpayKeyProvider;
	
	private final PaymentEventMetadataProvider eventMetadataProvider;
	
	private final CurrentUserProvider currentUserProvider;

	private final ObjectMapper objectMapper;
	
	private final UpiGatewayService upiGatewayService;
	private final PaymentEventBridge paymentEventBridge;

	public PaymentService(PaymentTransactionRepository paymentTransactionRepository, OrderClient orderClient,
			CartClient cartClient, RazorpayClient razorpayClient, RazorpayKeyProvider razorpayKeyProvider,
			PaymentEventMetadataProvider eventMetadataProvider, CurrentUserProvider currentUserProvider,
			ObjectMapper objectMapper, UpiGatewayService upiGatewayService,
			PaymentEventBridge paymentEventBridge) {

		this.paymentTransactionRepository = paymentTransactionRepository;
		this.orderClient = orderClient;
		this.cartClient = cartClient;
		this.razorpayClient = razorpayClient;
		this.razorpayKeyProvider = razorpayKeyProvider;
		this.eventMetadataProvider = eventMetadataProvider;
		this.currentUserProvider = currentUserProvider;
		this.objectMapper = objectMapper;
		this.upiGatewayService = upiGatewayService;
		this.paymentEventBridge = paymentEventBridge;
	}

	@Override
	public PaymentResponse createPayment(String userId, CreatePaymentRequest request) {

		// 1. Order Fetch
		OrderResponse order = orderClient.getOrder(request.getOrderId()).getData();

		if (order == null) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND);
		}

		// 2. Already Paid?
		PaymentTransaction existing = paymentTransactionRepository.findByOrderId(order.getOrderId()).orElse(null);

		if (existing != null && MaithilConstants.PAYMENT_SUCCESS.equals(existing.getStatus())) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_ALREADY_PAID_MESSAGE);
		}

		// 3. Existing Pending Payment
		if (existing != null && MaithilConstants.PAYMENT_PENDING.equals(existing.getStatus())) {

			return map(existing);
		}

		// 4. Create Payment Transaction
		PaymentTransaction payment = new PaymentTransaction();

		payment.setPaymentId(UUID.randomUUID());

		payment.setUserId(UUID.fromString(userId));

		payment.setOrderId(order.getOrderId());

		payment.setAmount(order.getToPay());

		payment.setCurrency(MaithilConstants.INR);

		payment.setPaymentProvider(MaithilConstants.RAZORPAY);

		payment.setStatus(MaithilConstants.PAYMENT_PENDING);

		payment.setPaymentMethod("RAZORPAY");

		payment.setIdempotencyKey(UUID.randomUUID().toString());

		// Razorpay integration ke baad
		// payment.setGatewayOrderId(...);

		try {

			JSONObject options = new JSONObject();

			options.put("amount", order.getToPay().multiply(BigDecimal.valueOf(100)).intValue());

			options.put("currency", MaithilConstants.INR);

			options.put("receipt", payment.getPaymentId().toString());

			Order razorpayOrder = razorpayClient.orders.create(options);

			payment.setProviderOrderId(razorpayOrder.get("id"));

		} catch (RazorpayException e) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_PROVIDER_ERROR);
		}

		paymentTransactionRepository.save(payment);

		return map(payment);
	}
	
	@SuppressWarnings("unchecked")
	@Override
	public PaymentResponse createPaymentUPIGateWay(MaithilPrincipal principal, CreatePaymentRequest request) {

		// 1. Fetch order
		OrderResponse order = orderClient.getOrder(request.getOrderId()).getData();

		if (order == null) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_NOT_FOUND);
		}

		// 2. Check existing payment
		PaymentTransaction existing = paymentTransactionRepository.findByOrderId(order.getOrderId()).orElse(null);

		if (existing != null && MaithilConstants.PAYMENT_SUCCESS.equals(existing.getStatus())) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.ORDER_ALREADY_PAID_MESSAGE);
		}

		if (existing != null && MaithilConstants.PAYMENT_PENDING.equals(existing.getStatus())) {

			return map(existing);
		}

		// 3. Create local payment transaction
		PaymentTransaction payment = new PaymentTransaction();

		payment.setPaymentId(UUID.randomUUID());
		payment.setUserId(UUID.fromString(principal.getUserId()));
		payment.setOrderId(order.getOrderId());
		payment.setAmount(order.getToPay());
		payment.setCurrency(MaithilConstants.INR);

		// Use your own gateway provider constant here
		payment.setPaymentProvider("UPI_GATEWAY");

		payment.setStatus(MaithilConstants.PAYMENT_PENDING);
		payment.setPaymentMethod("UPI");
		payment.setIdempotencyKey(UUID.randomUUID().toString());

		// 4. Create order on Laravel UPI Gateway
		try {

			Map<String, Object> gatewayResponse = upiGatewayService.createOrder(payment.getOrderId().toString(),
					payment.getAmount().doubleValue(), principal);

			if (gatewayResponse == null || !Boolean.TRUE.equals(gatewayResponse.get("success"))) {

				throw new RuntimeException("Gateway order creation failed");
			}

			// Extract data from gateway response
			Map<String, Object> data = (Map<String, Object>) gatewayResponse.get("data");

			if (data == null || data.get("order_id") == null) {
				throw new RuntimeException("Gateway order ID missing");
			}

			// IMPORTANT: This ID will be used to find payment during webhook.
			payment.setProviderOrderId(String.valueOf(data.get("order_id")));
			
			UPIPaymentResponse upiPaymentResponse = new UPIPaymentResponse();
			
			upiPaymentResponse.setProviderOrderId(String.valueOf(data.get("order_id")));
			upiPaymentResponse.setClientOrderId(String.valueOf(data.get("client_order_id")));
			upiPaymentResponse.setAmount(
				    new BigDecimal(data.get("amount").toString())
				);			upiPaymentResponse.setCurrency(String.valueOf(data.get("currency")));
			upiPaymentResponse.setStatus(String.valueOf(data.get("status")));
			upiPaymentResponse.setPaymentUrl(String.valueOf(data.get("payment_url")));
			upiPaymentResponse.setUpiIntent(String.valueOf(data.get("upi_intent")));
			upiPaymentResponse.setExpiresAt(OffsetDateTime.parse((CharSequence) data.get("expires_at")));
			
			// Save local transaction
			payment = paymentTransactionRepository.save(payment);

			PaymentResponse response =  map(payment);
			
			response.setUpiPaymentResponse(upiPaymentResponse);
			
			return response;

		} catch (Exception e) {

			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_PROVIDER_ERROR);
		}
	}

	private PaymentResponse map(PaymentTransaction payment) {

		PaymentResponse response = new PaymentResponse();

		response.setPaymentId(payment.getPaymentId());

		response.setOrderId(payment.getOrderId());

		response.setUserId(payment.getUserId());

		response.setAmount(payment.getAmount());

		response.setCurrency(payment.getCurrency());

		response.setGateway(payment.getPaymentProvider());

		response.setGatewayOrderId(payment.getProviderOrderId());

		response.setRazorpayKey(razorpayKeyProvider.getRazorpayKey());

		response.setGatewayPaymentId(payment.getProviderPaymentId());

		response.setStatus(payment.getStatus());

		response.setCreatedAt(payment.getCreatedAt());

		response.setUpdatedAt(payment.getUpdatedAt());

		return response;
	}

	@Override
	@Transactional(readOnly = true)
	public PaymentResponse getPayment(UUID paymentId, String userId) {

		PaymentTransaction payment = paymentTransactionRepository
				.findByPaymentIdAndUserId(paymentId, UUID.fromString(userId)).orElseThrow(
						() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_NOT_FOUND));

		return map(payment);
	}

	@Override
	@Transactional(readOnly = true)
	public PaymentResponse getPaymentByOrder(UUID orderId, String userId) {

		PaymentTransaction payment = paymentTransactionRepository.findByOrderId(orderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_NOT_FOUND));

		if (!payment.getUserId().equals(UUID.fromString(userId))) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_NOT_FOUND);
		}

		return map(payment);
	}

	@Override
	public void handleWebhook(String payload, String signature) {

		verifyWebhookSignature(payload, signature);
		RazorpayWebhookRequest request = parseWebhookPayload(payload);

		String providerOrderId = request.getProviderOrderId();
		if (providerOrderId == null) {
			return;
		}

		if (isPaymentFailedWebhook(request)) {
			PaymentTransaction payment = paymentTransactionRepository.findByProviderOrderId(providerOrderId)
					.orElseThrow(() -> new MaithilException(MaithilConstants.FAILED_STATUS,
							MaithilConstants.PAYMENT_NOT_FOUND));
			if (MaithilConstants.PAYMENT_SUCCESS.equals(payment.getStatus())
					|| MaithilConstants.PAYMENT_FAILED.equals(payment.getStatus())) {
				return;
			}
			payment.setStatus(MaithilConstants.PAYMENT_FAILED);
			payment.setFailureReason("Webhook event: " + request.getEvent());
			paymentTransactionRepository.save(payment);
			eventMetadataProvider.getEventMetadata().put("userId", payment.getUserId().toString());
			eventMetadataProvider.getEventMetadata().put("reason", payment.getFailureReason());
			eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE",
					"FAIL-" + Instant.now().toEpochMilli());
			paymentEventBridge.publishPaymentFailed(map(payment));
			return;
		}

		if (!isPaymentSuccessWebhook(request) || request.getProviderPaymentId() == null) {
			return;
		}

		PaymentTransaction payment = paymentTransactionRepository.findByProviderOrderId(providerOrderId).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_NOT_FOUND));

		// Idempotency
		if (MaithilConstants.PAYMENT_SUCCESS.equals(payment.getStatus())) {
			return;
		}

		PaymentResponse response = processSuccessfulPayment(payment, request.getProviderPaymentId(), signature);
		paymentEventBridge.publishPaymentSuccess(response);
	}
	
	@Override
	public void handleGatewayWebhook(
	        String payload,
	        String gatewaySignature,
	        String eventId,
			String eventType) {

		try {
			// 1. Parse payload
			JsonNode root = objectMapper.readTree(payload);

			String payloadEventId = textAt(root, "event_id");
			String payloadEventType = textAt(root, "event");

			JsonNode data = root.path("data");

			String environment = textAt(data, "environment");

			if (data.isMissingNode() || data.isNull()) {
				throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Invalid gateway webhook payload");
			}

			// 2. Validate event identity
			if (eventId == null || eventType == null || !eventId.equals(payloadEventId)
					|| !eventType.equals(payloadEventType)) {

				throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Webhook event identity mismatch");
			}

			// 3. Select environment-specific secret
			String secret = switch (environment == null ? "" : environment.toLowerCase()) {
			case "live" -> gatewayLiveWebhookSecret;
			case "sandbox" -> gatewaySandboxWebhookSecret;
			default -> throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Invalid gateway environment");
			};

			// 4. Verify gateway signature
			verifyGatewayWebhookSignature(payload, gatewaySignature, secret);

			// 5. Extract order details
			String gatewayOrderId = textAt(data, "order_id");
			String status = textAt(data, "status");
			String currency = textAt(data, "currency");
			String utr = textAt(data, "utr");

			JsonNode amountNode = data.path("amount");

			if (gatewayOrderId == null || amountNode.isMissingNode() || amountNode.isNull()) {

				throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Incomplete gateway payment details");
			}

			BigDecimal amount = new BigDecimal(amountNode.asText());

			// 6. Find our payment transaction
			PaymentTransaction payment = paymentTransactionRepository.findByProviderOrderId(gatewayOrderId).orElseThrow(
					() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_NOT_FOUND));

			// 7. Validate amount and currency
			if (payment.getAmount().compareTo(amount) != 0 || !payment.getCurrency().equalsIgnoreCase(currency)) {

				throw new MaithilException(MaithilConstants.FAILED_STATUS, "Payment amount or currency mismatch");
			}

			// 8. Already paid? Do not process again.
			if (MaithilConstants.PAYMENT_SUCCESS.equals(payment.getStatus())) {
				return;
			}

			// 9. Process event
			switch (eventType) {

			case "order.paid" -> {

				if (!"paid".equalsIgnoreCase(status)) {
					throw new MaithilException(MaithilConstants.FAILED_STATUS, "Invalid paid event status");
				}

				PaymentResponse response = processSuccessfulPayment(payment, utr != null ? utr : gatewayOrderId, gatewaySignature);
				paymentEventBridge.publishPaymentSuccess(response);
			}

			case "order.expired", "order.failed", "payment.failed" -> {
				if ("order.expired".equals(eventType) && !"expired".equalsIgnoreCase(status)) {
					throw new MaithilException(MaithilConstants.FAILED_STATUS, "Invalid expired event status");
				}

				payment.setStatus("order.expired".equals(eventType) ? "EXPIRED" : MaithilConstants.PAYMENT_FAILED);
				payment.setFailureReason("Gateway webhook event: " + eventType);
				paymentTransactionRepository.save(payment);
				eventMetadataProvider.getEventMetadata().put("userId", payment.getUserId().toString());
				eventMetadataProvider.getEventMetadata().put("reason", payment.getFailureReason());
				eventMetadataProvider.getEventMetadata().put("IDEMPOTENCY-VALUE",
						"FAIL-" + Instant.now().toEpochMilli());
				paymentEventBridge.publishPaymentFailed(map(payment));
			}

			default -> {
				// Valid but currently unsupported event.
				// Do not change the payment state.
			}
			}

		} catch (MaithilException ex) {
			throw ex;

		} catch (Exception ex) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, "Gateway webhook processing failed");
		}
	}

	private void verifyGatewayWebhookSignature(
	        String payload,
	        String signatureHeader,
			String secret) {

		if (payload == null || signatureHeader == null || secret == null || secret.isBlank()) {

			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Missing gateway webhook signature");
		}

		try {
			Map<String, String> signatureParts = new HashMap<>();

			for (String part : signatureHeader.split(",")) {
				String[] pair = part.trim().split("=", 2);

				if (pair.length == 2) {
					signatureParts.put(pair[0].trim(), pair[1].trim());
				}
			}

			String timestamp = signatureParts.get("t");
			String receivedSignature = signatureParts.get("v1");

			if (timestamp == null || receivedSignature == null) {
				throw new SecurityException("Invalid signature format");
			}

			long timestampValue = Long.parseLong(timestamp);
			long currentTime = Instant.now().getEpochSecond();

			if (Math.abs(currentTime - timestampValue) > 300) {
				throw new SecurityException("Webhook timestamp expired");
			}

			String signedPayload = timestamp + "." + payload;

			Mac mac = Mac.getInstance("HmacSHA256");

			SecretKeySpec keySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");

			mac.init(keySpec);

			byte[] expectedSignature = mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));

			byte[] actualSignature = java.util.HexFormat.of().parseHex(receivedSignature);

			if (!MessageDigest.isEqual(expectedSignature, actualSignature)) {
				throw new SecurityException("Invalid gateway webhook signature");
			}

		} catch (Exception ex) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, "Gateway webhook signature verification failed");
		}
	}

	@PublishMaithilEvent(eventType = MaithilConstants.PAYMENT_SUCCESS, entityType = MaithilConstants.ENTITY_PAYMENT, entityIdField = "paymentId", correlationIdField = "orderId")
	@Override
	public PaymentResponse verifyPayment(VerifyPaymentRequest request) {

		PaymentTransaction payment = paymentTransactionRepository.findById(request.getPaymentId()).orElseThrow(
				() -> new MaithilException(MaithilConstants.FAILED_STATUS, MaithilConstants.PAYMENT_NOT_FOUND));

		validatePaymentOwner(payment);

		if (MaithilConstants.PAYMENT_SUCCESS.equals(payment.getStatus())) {
			return map(payment);
		}

		validateProviderOrder(payment, request);
		verifyRazorpaySignature(request.getProviderOrderId(), request.getProviderPaymentId(),
				request.getProviderSignature());

		return processSuccessfulPayment(payment, request.getProviderPaymentId(), request.getProviderSignature());
	}

	private void validatePaymentOwner(PaymentTransaction payment) {
		MaithilPrincipal principal = currentUserProvider.getCurrentUser();

		if (principal == null || principal.getUserId() == null
				|| !payment.getUserId().toString().equals(principal.getUserId())) {
			throw new MaithilException(MaithilConstants.UNAUTHORIZED, "Invalid payment owner");
		}
	}

	private void validateProviderOrder(PaymentTransaction payment, VerifyPaymentRequest request) {
		if (request.getProviderOrderId() == null || request.getProviderPaymentId() == null
				|| request.getProviderSignature() == null) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Invalid payment verification request");
		}

		if (!request.getProviderOrderId().equals(payment.getProviderOrderId())) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, "Payment order mismatch");
		}
	}

	private void verifyRazorpaySignature(String providerOrderId, String providerPaymentId, String providerSignature) {
		try {
			String payload = providerOrderId + "|" + providerPaymentId;
			verifySignature(payload, providerSignature, razorpayKeyProvider.getRazorpaySecret(), "Invalid payment signature");
		} catch (MaithilException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, "Payment signature verification failed");
		}
	}

	private void verifyWebhookSignature(String payload, String signature) {
		verifySignature(payload, signature, razorpayKeyProvider.getRazorpayWebhookSecret(), "Invalid webhook signature");
	}

	private void verifySignature(String payload, String signature, String secret, String errorMessage) {
		if (payload == null || signature == null || secret == null || secret.isBlank()) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, errorMessage);
		}

		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			SecretKeySpec keySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
			mac.init(keySpec);

			String generatedSignature = bytesToHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
			boolean valid = MessageDigest.isEqual(generatedSignature.getBytes(StandardCharsets.UTF_8),
					signature.getBytes(StandardCharsets.UTF_8));

			if (!valid) {
				throw new MaithilException(MaithilConstants.FAILED_STATUS, errorMessage);
			}
		} catch (MaithilException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MaithilException(MaithilConstants.FAILED_STATUS, errorMessage);
		}
	}

	private RazorpayWebhookRequest parseWebhookPayload(String payload) {
		try {
			JsonNode root = objectMapper.readTree(payload);
			RazorpayWebhookRequest request = new RazorpayWebhookRequest();

			request.setEvent(textAt(root, "event"));
			request.setProviderOrderId(textAt(root, "providerOrderId"));
			request.setProviderPaymentId(textAt(root, "providerPaymentId"));

			JsonNode payment = root.at("/payload/payment/entity");
			if (!payment.isMissingNode()) {
				request.setProviderOrderId(textAt(payment, "order_id"));
				request.setProviderPaymentId(textAt(payment, "id"));
			}

			JsonNode order = root.at("/payload/order/entity");
			if (request.getProviderOrderId() == null && !order.isMissingNode()) {
				request.setProviderOrderId(textAt(order, "id"));
			}

			return request;
		} catch (Exception ex) {
			throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Invalid webhook payload");
		}
	}

	private String textAt(JsonNode node, String fieldName) {
		JsonNode value = node.get(fieldName);
		if (value == null || value.isNull()) {
			return null;
		}
		return value.asText();
	}

	private boolean isPaymentSuccessWebhook(RazorpayWebhookRequest request) {
		return "payment.captured".equals(request.getEvent()) || "order.paid".equals(request.getEvent());
	}

	private boolean isPaymentFailedWebhook(RazorpayWebhookRequest request) {
		return "payment.failed".equals(request.getEvent()) || "order.expired".equals(request.getEvent());
	}

	private String bytesToHex(byte[] bytes) {
		StringBuilder hex = new StringBuilder(bytes.length * 2);
		for (byte value : bytes) {
			hex.append(String.format("%02x", value));
		}
		return hex.toString();
	}

	private PaymentResponse processSuccessfulPayment(PaymentTransaction payment, String providerPaymentId,
			String providerSignature) {
		payment.setProviderPaymentId(providerPaymentId);
		payment.setProviderSignature(providerSignature);
		payment.setStatus(MaithilConstants.PAYMENT_SUCCESS);
		payment.setPaymentMethod(MaithilConstants.PAYMENT_METHOD_ONLINE);
		payment.setIdempotencyKey(UUID.randomUUID().toString());
		paymentTransactionRepository.save(payment);

		orderClient.updateOrderStatus(payment.getOrderId(), String.valueOf(MaithilConstants.ORDER_CONFIRMED));

		//cartClient.clearCart(payment.getUserId().toString());

		MaithilPrincipal principal = currentUserProvider.getCurrentUser();
		if (principal != null) {
			eventMetadataProvider.getEventMetadata().put("email", principal.getEmail());
			eventMetadataProvider.getEventMetadata().put("fullName", principal.getFullName());
			eventMetadataProvider.getEventMetadata().put("userId", principal.getUserId());
		} else {
			eventMetadataProvider.getEventMetadata().put("userId", payment.getUserId().toString());
		}
		
		return map(payment);
	}

	
}
