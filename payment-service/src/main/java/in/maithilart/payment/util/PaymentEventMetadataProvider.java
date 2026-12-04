package in.maithilart.payment.util;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import in.maithilart.common.context.provider.EventMetadataProvider;

@Component
public class PaymentEventMetadataProvider implements EventMetadataProvider {

	private final ThreadLocal<Map<String, Object>> metadata = ThreadLocal.withInitial(HashMap::new);

	@Override
	public Map<String, Object> getEventMetadata() {
		return metadata.get();
	}
	
	@Override
	public void clear() {
	    metadata.remove();
	}
}
