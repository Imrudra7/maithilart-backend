package in.maithilart.product.util;

import org.springframework.beans.factory.annotation.Value;

import in.maithilart.common.context.provider.CommunicatorSecretProvider;

public class ProductCommSecretProvider implements CommunicatorSecretProvider {

	@Value("${communicator.secret}")
	private String secret;

	@Override
	public String getCommunicatorSecret() {
		return secret == null ? "PRODUCT_COMM_SECRET" : secret;
	}

}
