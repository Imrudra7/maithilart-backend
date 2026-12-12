package in.maithilart.payment.client;

import java.util.UUID;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;


import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.payment.client.dto.UserProfileResponse;
import in.maithilart.payment.config.FeignConfig;

@Component
@FeignClient(name = "user-service", url = "${user.service.url}", configuration = FeignConfig.class, primary = false)
public interface UserClient {

	@GetMapping("/user/api/profile/internal/{id}")
	MaithilResponse<UserProfileResponse> getUserProfile(@PathVariable UUID id);


}