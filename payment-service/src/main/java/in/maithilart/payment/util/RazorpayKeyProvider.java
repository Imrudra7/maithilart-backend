package in.maithilart.payment.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RazorpayKeyProvider {

	@Value("${RAZORPAY_KEY_ID}")
	private String key;

	@Value("${RAZORPAY_KEY_SECRET}")
	private String keySecret;

	@Value("${RAZORPAY_WEBHOOK_SECRET:}")
	private String webhookSecret;

	public String getRazorpayKey() {
		return this.key;
	}

	public String getRazorpaySecret() {
		return this.keySecret;
	}

	public String getRazorpayWebhookSecret() {
		if (this.webhookSecret == null || this.webhookSecret.isBlank()) {
			return this.keySecret;
		}
		return this.webhookSecret;
	}

}
