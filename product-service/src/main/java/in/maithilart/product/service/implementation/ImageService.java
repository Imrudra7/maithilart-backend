package in.maithilart.product.service.implementation;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cloudinary.Cloudinary;

@Service
public class ImageService {

    private static final Logger log = LoggerFactory.getLogger(ImageService.class);

    private final Cloudinary cloudinary;

    @Value("${maithil.product.image.max-size-bytes:5242880}")
    private long maxImageSizeBytes;

    @Value("${maithil.product.image.allowed-content-types:image/jpeg,image/png,image/webp}")
    private String allowedContentTypes;

    public ImageService(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    public String uploadImage(MultipartFile file, String folderName) throws IOException {
    	log.debug("uploadImage started."+folderName);
        validateImage(file);

        Map<String, Object> options = new HashMap<>();
        options.put("folder", "maithil_art/" + folderName); 
        
        Map uploadResult = cloudinary.uploader().upload(file.getBytes(), options);
        
        log.debug("result:"+uploadResult.get("secure_url").toString());
        
        return uploadResult.get("secure_url").toString(); 
    }

    private void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Image file is required.");
        }

        if (file.getSize() > maxImageSizeBytes) {
            throw new MaithilException(MaithilConstants.INVALID_REQUEST,
                    "Image file size must be less than " + toMb(maxImageSizeBytes) + " MB.");
        }

        String contentType = file.getContentType();
        List<String> allowedTypes = Arrays.stream(allowedContentTypes.split(","))
                .map(String::trim)
                .filter(type -> !type.isBlank())
                .toList();

        if (contentType == null || !allowedTypes.contains(contentType.toLowerCase())) {
            throw new MaithilException(MaithilConstants.INVALID_REQUEST,
                    "Only JPG, PNG, and WEBP image files are allowed.");
        }
    }

    private long toMb(long bytes) {
        return bytes / (1024 * 1024);
    }
}
