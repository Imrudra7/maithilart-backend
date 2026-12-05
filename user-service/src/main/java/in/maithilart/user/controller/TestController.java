package in.maithilart.user.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.user.utils.UserCurrentUserProvider;

import org.springframework.security.core.Authentication;

@Profile("dev")
@RestController
@RequestMapping("/user/api")
public class TestController {
	private final UserCurrentUserProvider currentUserProvider;
	
	public TestController (UserCurrentUserProvider currentUserProvider, UserCurrentUserProvider currentUserProvider2) {
		this.currentUserProvider = currentUserProvider2;
		
	}
	

    @GetMapping("/user")
    @PreAuthorize("hasRole('USER')")
    public String userApi() {
        return "Hello USER";
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminApi() {
        return "Hello ADMIN";
    }

    @GetMapping("/common")
    @PreAuthorize("hasAnyRole('USER','ADMIN')")
    public String commonApi() {
        return "Hello USER or ADMIN";
    }
    @GetMapping("/me")
    public String me() {
    	MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        return principal.getEmail(); // userId (JWT subject)
    }
}

