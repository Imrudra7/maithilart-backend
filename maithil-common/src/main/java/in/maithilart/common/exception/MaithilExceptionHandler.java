package in.maithilart.common.exception;

import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilErrorResponse;
import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class MaithilExceptionHandler {
	private static final Logger log = LoggerFactory.getLogger(MaithilExceptionHandler.class);

	public MaithilExceptionHandler() {
		System.out.println("######### HANDLER LOADED #########");
	}

	@ExceptionHandler(MaithilException.class)
	public ResponseEntity<MaithilErrorResponse> handleMaithilException(MaithilException ex) {

		MaithilErrorResponse response = new MaithilErrorResponse(ex.getErrorCode(), ex.getMessage());

		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<MaithilErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
		String message = ex.getBindingResult().getFieldErrors().stream()
				.map(err -> err.getField() + ": " + err.getDefaultMessage())
				.collect(Collectors.joining(", "));
		if (message.isBlank()) {
			message = "Validation failed";
		}
		log.warn("Request validation failed: {}", message);
		MaithilErrorResponse response = new MaithilErrorResponse(MaithilConstants.INVALID_DATA, message);
		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<MaithilErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
		String message = ex.getConstraintViolations().stream()
				.map(v -> v.getPropertyPath() + ": " + v.getMessage())
				.collect(Collectors.joining(", "));
		if (message.isBlank()) {
			message = "Validation failed";
		}
		log.warn("Constraint validation failed: {}", message);
		MaithilErrorResponse response = new MaithilErrorResponse(MaithilConstants.INVALID_DATA, message);
		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<MaithilErrorResponse> handleUnreadableMessage(HttpMessageNotReadableException ex) {
		log.warn("Malformed request payload: {}", ex.getMessage());
		MaithilErrorResponse response = new MaithilErrorResponse(MaithilConstants.INVALID_DATA, "Invalid request body");
		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<MaithilErrorResponse> handleGenericException(Exception ex) {

		log.error("Unhandled application exception", ex);

		MaithilErrorResponse response = new MaithilErrorResponse("INTERNAL_ERROR", "Something went wrong");

		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
	}
}
