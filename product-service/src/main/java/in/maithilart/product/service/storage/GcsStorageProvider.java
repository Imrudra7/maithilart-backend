package in.maithilart.product.service.storage;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;

@Service
@ConditionalOnProperty(name = "storage.provider", havingValue = "gcs")
public class GcsStorageProvider implements ImageStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(GcsStorageProvider.class);

    private final Storage storage;
    private final String bucketName;
    private final String publicBaseUrl;

    public GcsStorageProvider(
            @Value("${storage.gcs.bucket}") String bucketName,
            @Value("${storage.gcs.project-id:}") String projectId,
            @Value("${storage.gcs.credentials-path:}") String credentialsPath,
            @Value("${storage.gcs.public-base-url:https://storage.googleapis.com}") String publicBaseUrl) throws IOException {
        this.bucketName = bucketName;
        this.publicBaseUrl = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;

        StorageOptions.Builder builder = StorageOptions.newBuilder();
        if (projectId != null && !projectId.isBlank()) {
            builder.setProjectId(projectId);
        }
        if (credentialsPath != null && !credentialsPath.isBlank()) {
            try (FileInputStream fis = new FileInputStream(credentialsPath)) {
                builder.setCredentials(GoogleCredentials.fromStream(fis));
            }
        }
        this.storage = builder.build().getService();
    }

    @Override
    public String upload(byte[] bytes, String folderName, String originalFilename, String contentType) {
        String objectName = buildObjectKey(folderName, originalFilename);
        BlobId blobId = BlobId.of(bucketName, objectName);
        BlobInfo blobInfo = BlobInfo.newBuilder(blobId)
                .setContentType(contentType)
                .build();

        storage.create(blobInfo, bytes);
        String url = String.format("%s/%s/%s", publicBaseUrl, bucketName, objectName);
        log.debug("Uploaded image to GCS: {}", url);
        return url;
    }

    private String buildObjectKey(String folderName, String originalFilename) {
        String safeName = (originalFilename != null && !originalFilename.isBlank())
                ? originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_")
                : "image";
        return "maithil_art/" + folderName + "/" + UUID.randomUUID() + "_" + safeName;
    }
}
