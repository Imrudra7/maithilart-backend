package in.maithilart.auth.dto;

import java.util.UUID;

public class PasswordResetEventPayload {

    private UUID userId;
    private String email;
    private String fullName;
    private String resetToken;
    private int expiresInMinutes;

    public PasswordResetEventPayload() {
    }

    public PasswordResetEventPayload(UUID userId, String email, String fullName, String resetToken, int expiresInMinutes) {
        this.userId = userId;
        this.email = email;
        this.fullName = fullName;
        this.resetToken = resetToken;
        this.expiresInMinutes = expiresInMinutes;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getResetToken() {
        return resetToken;
    }

    public void setResetToken(String resetToken) {
        this.resetToken = resetToken;
    }

    public int getExpiresInMinutes() {
        return expiresInMinutes;
    }

    public void setExpiresInMinutes(int expiresInMinutes) {
        this.expiresInMinutes = expiresInMinutes;
    }
}
