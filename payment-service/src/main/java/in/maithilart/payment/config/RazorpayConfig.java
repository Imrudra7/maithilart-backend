package in.maithilart.payment.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;

import in.maithilart.payment.util.RazorpayKeyProvider;

@Configuration
public class RazorpayConfig {

	private final RazorpayKeyProvider razorpayKeyProvider;

	public RazorpayConfig(RazorpayKeyProvider razorpayKeyProvider) {
		this.razorpayKeyProvider = razorpayKeyProvider;
	}

	@Bean
	public RazorpayClient razorpayClient() throws RazorpayException {

		return new RazorpayClient(razorpayKeyProvider.getRazorpayKey(), razorpayKeyProvider.getRazorpaySecret());
	}
}