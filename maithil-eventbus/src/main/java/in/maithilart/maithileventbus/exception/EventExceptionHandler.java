package in.maithilart.maithileventbus.exception;

import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.exception.MaithilException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class EventExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(EventExceptionHandler.class);

	@ExceptionHandler(MaithilException.class)
	public ResponseEntity<MaithilResponse<Void>> handleMaithilException(MaithilException ex) {
		HttpStatus status = MaithilConstants.DATA_NOT_FOUND.equals(ex.getErrorCode())
				? HttpStatus.NOT_FOUND
				: HttpStatus.BAD_REQUEST;
		String code = ex.getErrorCode() != null ? ex.getErrorCode() : MaithilConstants.INVALID_REQUEST;
		return ResponseEntity.status(status).body(MaithilResponse.failure(code, ex.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<MaithilResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
		String msg = ex.getBindingResult().getFieldErrors().stream()
				.map(err -> err.getField() + ": " + err.getDefaultMessage())
				.collect(Collectors.joining(", "));
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
				.body(MaithilResponse.failure(MaithilConstants.INVALID_REQUEST, msg.isBlank() ? "Validation failed" : msg));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
			IllegalArgumentException.class })
	public ResponseEntity<MaithilResponse<Void>> handleBadRequest(Exception ex) {
		String msg = ex instanceof HttpMessageNotReadableException ? "Invalid request body" : ex.getMessage();
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
				.body(MaithilResponse.failure(MaithilConstants.INVALID_REQUEST, msg));
	}

	@ExceptionHandler({ AuthorizationDeniedException.class, AccessDeniedException.class })
	public ResponseEntity<MaithilResponse<Void>> handleAccessDenied(Exception ex) {
		return ResponseEntity.status(HttpStatus.FORBIDDEN)
				.body(MaithilResponse.failure("FORBIDDEN", "Access denied"));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<MaithilResponse<Void>> handleNotFound(NoResourceFoundException ex) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(MaithilResponse.failure(MaithilConstants.DATA_NOT_FOUND, "Resource not found"));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<MaithilResponse<Void>> handleGeneric(Exception ex) {
		log.error("Unhandled eventbus exception", ex);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(MaithilResponse.failure(MaithilConstants.FAILED_STATUS, "Internal eventbus error"));
	}
}
