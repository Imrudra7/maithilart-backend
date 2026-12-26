package in.maithilart.product.service.storage;

import java.io.ByteArrayInputStream;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.models.BlobHttpHeaders;

@Service
@ConditionalOnProperty(name = "storage.provider", havingValue = "azure")
public class AzureBlobStorageProvider implements ImageStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(AzureBlobStorageProvider.class);

    private final BlobContainerClient containerClient;

    public AzureBlobStorageProvider(
            @Value("${storage.azure.connection-string}") String connectionString,
            @Value("${storage.azure.container}") String containerName) {
        BlobServiceClient serviceClient = new BlobServiceClientBuilder()
                .connectionString(connectionString)
                .buildClient();
        this.containerClient = serviceClient.getBlobContainerClient(containerName);
    }

    @Override
    public String upload(byte[] bytes, String folderName, String originalFilename, String contentType) {
        String blobName = buildObjectKey(folderName, originalFilename);
        BlobClient blobClient = containerClient.getBlobClient(blobName);
        blobClient.upload(new ByteArrayInputStream(bytes), bytes.length, true);
        if (contentType != null && !contentType.isBlank()) {
            blobClient.setHttpHeaders(new BlobHttpHeaders().setContentType(contentType));
        }
        String url = blobClient.getBlobUrl();
        log.debug("Uploaded image to Azure Blob: {}", url);
        return url;
    }

    private String buildObjectKey(String folderName, String originalFilename) {
        String safeName = (originalFilename != null && !originalFilename.isBlank())
                ? originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_")
                : "image";
        return "maithil_art/" + folderName + "/" + UUID.randomUUID() + "_" + safeName;
    }
}
