package in.maithilart.product.controller;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/product/api/config")
public class UploadConfigController {

    @Value("${maithil.product.image.max-size-bytes:5242880}")
    private long maxImageSizeBytes;

    @Value("${maithil.product.image.allowed-content-types:image/jpeg,image/png,image/webp}")
    private String allowedContentTypes;

    @Value("${maithil.product.image.webp-conversion-enabled:true}")
    private boolean webpConversionEnabled;

    @GetMapping("/upload")
    public ResponseEntity<Map<String, Object>> getUploadConfig() {
        List<String> allowedTypes = Arrays.stream(allowedContentTypes.split(","))
                .map(String::trim)
                .filter(type -> !type.isBlank())
                .toList();

        return ResponseEntity.ok(Map.of(
                "maxFileSizeBytes", maxImageSizeBytes,
                "maxFileSizeMb", maxImageSizeBytes / (1024 * 1024),
                "allowedContentTypes", allowedTypes,
                "webpConversionEnabled", webpConversionEnabled
        ));
    }
}
