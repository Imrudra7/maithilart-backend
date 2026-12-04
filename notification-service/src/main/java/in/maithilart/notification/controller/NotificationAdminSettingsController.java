package in.maithilart.notification.controller;

import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.notification.dto.EmailMessage;
import in.maithilart.notification.dto.EmailProviderResult;
import in.maithilart.notification.dto.NotificationHealthResponse;
import in.maithilart.notification.dto.TestEmailRequest;
import in.maithilart.notification.provider.email.EmailProvider;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/notification/api/admin/settings")
@PreAuthorize("hasRole('ADMIN')")
public class NotificationAdminSettingsController {

	private final EmailProvider emailProvider;
	private final String senderEmail;
	private final String senderName;
	private final String apiKey;

	public NotificationAdminSettingsController(EmailProvider emailProvider,
			@Value("${brevo.sender.email:}") String senderEmail,
			@Value("${brevo.sender.name:}") String senderName,
			@Value("${brevo.api.key:}") String apiKey) {
		this.emailProvider = emailProvider;
		this.senderEmail = senderEmail;
		this.senderName = senderName;
		this.apiKey = apiKey;
	}

	@GetMapping("/health")
	public ResponseEntity<MaithilResponse<NotificationHealthResponse>> getHealth() {
		NotificationHealthResponse response = new NotificationHealthResponse();
		response.setProvider("BREVO");
		response.setSenderEmail(maskEmail(senderEmail));
		response.setSenderName(senderName);
		response.setConfigured(!senderEmail.isBlank() && !senderName.isBlank() && !apiKey.isBlank());
		response.setStatus(response.isConfigured() ? "READY" : "CONFIG_INCOMPLETE");

		return ResponseEntity.ok(MaithilResponse.success("NOTIFICATION_HEALTH_FETCHED",
				"Notification health fetched successfully", response));
	}

	@PostMapping("/test-email")
	public ResponseEntity<MaithilResponse<EmailProviderResult>> sendTestEmail(
			@Valid @RequestBody TestEmailRequest request) {
		try {
			EmailMessage message = new EmailMessage();
			message.setTo(List.of(request.getTo().trim()));
			message.setSubject("MaithilHaat notification test");
			message.setTextBody("Test email sent from Haat Manager at " + Instant.now());
			message.setHtmlBody("""
					<div style="font-family:Arial,sans-serif;line-height:1.6;color:#25140d">
						<h2>MaithilHaat notification test</h2>
						<p>Your notification provider is working.</p>
					</div>
					""");

			EmailProviderResult result = emailProvider.send(message);
			return ResponseEntity.ok(MaithilResponse.success("TEST_EMAIL_SENT",
					"Test email submitted successfully", result));
		} catch (Exception ex) {
			throw new MaithilException("TEST_EMAIL_FAILED", "Test email could not be sent.", ex);
		}
	}

	private String maskEmail(String email) {
		if (email == null || email.isBlank() || !email.contains("@")) {
			return "";
		}
		String[] parts = email.split("@", 2);
		String name = parts[0];
		String prefix = name.length() <= 2 ? name : name.substring(0, 2);
		return prefix + "***@" + parts[1];
	}
}
