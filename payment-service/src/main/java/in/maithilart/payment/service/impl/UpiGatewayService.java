package in.maithilart.payment.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.payment.client.UserClient;
import in.maithilart.payment.client.dto.UserProfileResponse;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class UpiGatewayService {
	
	private Logger log = LoggerFactory.getLogger(UpiGatewayService.class);

	@Value("${upi.gateway.base-url}")
	private String gatewayBaseUrl;

	@Value("${upi.gateway.api-key}")
	private String apiKey;

	@Value("${upi.gateway.api-secret}")
	private String apiSecret;
	
	@Value("${maithilart.frontend.base-url}")
	private String frontendBaseUrl;
	
	private final UserClient userClient;

	private final RestTemplate restTemplate = new RestTemplate();
	
	public UpiGatewayService (UserClient userClient) {
		this.userClient = userClient;
		
	}

	@SuppressWarnings("null")
	public Map<String, Object> createOrder(String orderId, double amount, MaithilPrincipal principal) {

		String url = gatewayBaseUrl.replaceAll("/+$", "") + "/api/v1/orders";
		
		String userId = principal.getUserId();
		String userEmail = principal.getEmail();
		String userFullName = principal.getFullName();
		
		UserProfileResponse userProfileResponse = userClient.getUserProfile(UUID.fromString(userId)).getData();
		
		String customerPhone = userProfileResponse.getPhoneNumber();
		
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(MediaType.APPLICATION_JSON);
		headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));

		headers.set("X-Api-Key", apiKey);
		headers.set("X-Api-Secret", apiSecret);

		Map<String, Object> requestBody = new HashMap<>();

		requestBody.put("amount", amount);
		requestBody.put("client_order_id", orderId);
		requestBody.put("customer_name", userFullName);
		requestBody.put("customer_email", userEmail);

		if (customerPhone != null && !customerPhone.isBlank()) {
			requestBody.put("customer_mobile", customerPhone);
		}

		requestBody.put(
			    "redirect_url",
			    frontendBaseUrl.replaceAll("/+$", "") + "/payment/return"
			);
		
		HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);

		try {
			ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.POST, entity, Map.class);

			return response.getBody();

		} catch (HttpStatusCodeException e) {

			// Actual Laravel error response
			log.error("Gateway HTTP Status: " + e.getStatusCode());

			log.error("Gateway Error Body: " + e.getResponseBodyAsString());

			throw new MaithilException(MaithilConstants.FAILED_STATUS,"Gateway rejected request: " + e.getResponseBodyAsString(), e);

		} catch (RestClientException e) {

			log.error("Gateway Connection Error: " + e.getMessage());

			throw new MaithilException(MaithilConstants.FAILED_STATUS, "Unable to connect to payment gateway", e);
		}
	}
}