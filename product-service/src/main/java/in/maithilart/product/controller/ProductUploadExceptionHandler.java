package in.maithilart.product.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import in.maithilart.common.dto.MaithilErrorResponse;

@RestControllerAdvice
public class ProductUploadExceptionHandler {
	private static final Logger log = LoggerFactory.getLogger(ProductUploadExceptionHandler.class);

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ResponseEntity<MaithilErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
		log.warn("Product image upload rejected because file size exceeded the configured limit.", ex);
		return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
				.body(new MaithilErrorResponse("IMAGE_TOO_LARGE", "Image file size is too large."));
	}

	@ExceptionHandler(MultipartException.class)
	public ResponseEntity<MaithilErrorResponse> handleMultipart(MultipartException ex) {
		log.warn("Product multipart request rejected.", ex);
		return ResponseEntity.badRequest()
				.body(new MaithilErrorResponse("INVALID_MULTIPART_REQUEST",
						"Image upload request is invalid. Please check file size and file type."));
	}
}
