package in.maithilart.user.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import in.maithilart.common.context.provider.MicroserviceNameProvider;

@Component
public class UserMicroserviceNameProvider implements MicroserviceNameProvider {

	@Value("${spring.application.name}")
	private String applicationName;

	@Override
	public String getMicroservicename() {
		// TODO Auto-generated method stub
		return applicationName;
	}

}