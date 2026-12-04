package in.maithilart.maithileventbus.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import in.maithilart.common.context.provider.MicroserviceNameProvider;

@Component
public class EventbusMicroserviceNameProvider implements MicroserviceNameProvider {

	@Value("${spring.application.name}")
	private String applicationName;

	@Override
	public String getMicroservicename() {
		return applicationName;
	}
}
