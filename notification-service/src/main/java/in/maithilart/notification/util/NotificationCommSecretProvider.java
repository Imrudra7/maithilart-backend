package in.maithilart.notification.util;

import org.springframework.beans.factory.annotation.Value;

import in.maithilart.common.context.provider.CommunicatorSecretProvider;

public class NotificationCommSecretProvider implements CommunicatorSecretProvider {

	@Value("${communicator.secret}")
	private String secret;

	@Override
	public String getCommunicatorSecret() {
		return secret == null ? "payment-COMM_SECRET" : secret;
	}

}
