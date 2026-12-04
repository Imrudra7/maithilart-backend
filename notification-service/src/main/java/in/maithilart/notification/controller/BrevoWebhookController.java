package in.maithilart.notification.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.notification.dto.BrevoWebhookResponse;
import in.maithilart.notification.service.BrevoWebhookService;

@RestController
@RequestMapping("/notification/api/public/brevo")
public class BrevoWebhookController {

	private final BrevoWebhookService brevoWebhookService;

	public BrevoWebhookController(BrevoWebhookService brevoWebhookService) {
		this.brevoWebhookService = brevoWebhookService;
	}

	@PostMapping("/webhook")
	public ResponseEntity<MaithilResponse<BrevoWebhookResponse>> receive(
			@RequestBody Map<String, Object> payload,
			@RequestHeader(value = "X-Brevo-Webhook-Secret", required = false) String headerSecret,
			@RequestParam(value = "secret", required = false) String querySecret) {

		brevoWebhookService.verifySecret(headerSecret, querySecret);
		BrevoWebhookResponse response = brevoWebhookService.handle(payload);

		return ResponseEntity.ok(MaithilResponse.success("BREVO_WEBHOOK_PROCESSED",
				"Brevo webhook processed.", response));
	}
}
