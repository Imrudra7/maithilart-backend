package in.maithilart.product.service.storage;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import com.cloudinary.Cloudinary;

@Service
@Primary
@ConditionalOnProperty(name = "storage.provider", havingValue = "cloudinary", matchIfMissing = true)
public class CloudinaryStorageProvider implements ImageStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryStorageProvider.class);

    private final Cloudinary cloudinary;

    public CloudinaryStorageProvider(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    @Override
    public String upload(byte[] bytes, String folderName, String originalFilename, String contentType) throws IOException {
        Map<String, Object> options = new HashMap<>();
        options.put("folder", "maithil_art/" + folderName);

        Map<?, ?> uploadResult = cloudinary.uploader().upload(bytes, options);
        String url = uploadResult.get("secure_url").toString();
        log.debug("Uploaded image to Cloudinary: {}", url);
        return url;
    }
}
