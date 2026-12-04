package in.maithilart.batch.exception;

public class JobConflictException extends RuntimeException {

    public JobConflictException(String message) {
        super(message);
    }
}
