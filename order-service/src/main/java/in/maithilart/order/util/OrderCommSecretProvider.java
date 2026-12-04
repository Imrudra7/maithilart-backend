package in.maithilart.order.util;

import org.springframework.beans.factory.annotation.Value;

import in.maithilart.common.context.provider.CommunicatorSecretProvider;

public class OrderCommSecretProvider implements CommunicatorSecretProvider {

	@Value("${communicator.secret}")
	private String secret;

	@Override
	public String getCommunicatorSecret() {
		return secret == null ? "ORDER-COMM_SECRET" : secret;
	}

}
