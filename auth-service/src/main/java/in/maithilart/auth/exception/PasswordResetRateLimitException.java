package in.maithilart.auth.exception;

public class PasswordResetRateLimitException extends RuntimeException {

    public PasswordResetRateLimitException(String message) {
        super(message);
    }
}
