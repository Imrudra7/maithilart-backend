package in.maithilart.auth.dto;

import jakarta.validation.constraints.NotBlank;

public class GoogleOAuthRequest {

    @NotBlank(message = "Google credential token is required")
    private String credential;

    public String getCredential() {
        return credential;
    }

    public void setCredential(String credential) {
        this.credential = credential;
    }
}
