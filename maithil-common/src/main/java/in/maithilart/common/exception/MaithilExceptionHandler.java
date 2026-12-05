package in.maithilart.common.exception;

import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import feign.FeignException;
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
		HttpStatus status = HttpStatus.BAD_REQUEST;
		if (MaithilConstants.CONFLICT.equals(ex.getErrorCode())) {
			status = HttpStatus.CONFLICT;
		} else if (MaithilConstants.UNAUTHORIZED.equals(ex.getErrorCode())) {
			status = HttpStatus.UNAUTHORIZED;
		} else if (MaithilConstants.FORBIDDEN.equals(ex.getErrorCode())) {
			status = HttpStatus.FORBIDDEN;
		} else if (MaithilConstants.DATA_NOT_FOUND.equals(ex.getErrorCode())
				|| MaithilConstants.PAYMENT_NOT_FOUND.equals(ex.getErrorCode())) {
			status = HttpStatus.NOT_FOUND;
		}
		return ResponseEntity.status(status).body(response);
	}

	@ExceptionHandler(SecurityException.class)
	public ResponseEntity<MaithilErrorResponse> handleSecurityException(SecurityException ex) {
		log.warn("Security exception: {}", ex.getMessage());
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.body(new MaithilErrorResponse(MaithilConstants.UNAUTHORIZED, ex.getMessage()));
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<MaithilErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
		String msg = "Invalid parameter '" + ex.getName() + "'";
		log.warn("Type mismatch: {}", msg);
		return ResponseEntity.badRequest()
				.body(new MaithilErrorResponse(MaithilConstants.INVALID_DATA, msg));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<MaithilErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
		log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new MaithilErrorResponse(MaithilConstants.CONFLICT, "Operation conflicted with existing data"));
	}

	@ExceptionHandler(FeignException.class)
	public ResponseEntity<MaithilErrorResponse> handleFeignException(FeignException ex) {
		int code = ex.status();
		if (code >= 400 && code < 500) {
			log.warn("Downstream client error ({}): {}", code, ex.getMessage());
			return ResponseEntity.status(code)
					.body(new MaithilErrorResponse(MaithilConstants.FAILED_STATUS, "Downstream request rejected"));
		}
		log.error("Downstream service failure ({}): {}", code, ex.getMessage());
		return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
				.body(new MaithilErrorResponse(MaithilConstants.INTERNAL_ERROR, "Downstream service unavailable"));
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
		String simpleName = ex.getClass().getSimpleName();
		if ("AccessDeniedException".equals(simpleName) || "AuthorizationDeniedException".equals(simpleName)) {
			log.warn("Access denied: {}", ex.getMessage());
			return ResponseEntity.status(HttpStatus.FORBIDDEN)
					.body(new MaithilErrorResponse(MaithilConstants.FORBIDDEN, "Access denied"));
		}
		if ("NoResourceFoundException".equals(simpleName)) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND)
					.body(new MaithilErrorResponse(MaithilConstants.DATA_NOT_FOUND, "Resource not found"));
		}
		if ("HttpRequestMethodNotSupportedException".equals(simpleName)
				|| "MethodNotAllowedException".equals(simpleName)) {
			return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
					.body(new MaithilErrorResponse(MaithilConstants.INVALID_REQUEST, ex.getMessage()));
		}
		if ("MissingRequestHeaderException".equals(simpleName)
				|| "MissingServletRequestParameterException".equals(simpleName)
				|| "MissingRequestValueException".equals(simpleName)) {
			return ResponseEntity.badRequest()
					.body(new MaithilErrorResponse(MaithilConstants.INVALID_DATA, ex.getMessage()));
		}

		log.error("Unhandled application exception", ex);

		MaithilErrorResponse response = new MaithilErrorResponse("INTERNAL_ERROR", "Something went wrong");

		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
	}
}
