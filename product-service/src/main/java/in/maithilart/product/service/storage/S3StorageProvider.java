package in.maithilart.product.service.storage;

import java.net.URI;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service
@ConditionalOnProperty(name = "storage.provider", havingValue = "s3")
public class S3StorageProvider implements ImageStorageProvider {

    private static final Logger log = LoggerFactory.getLogger(S3StorageProvider.class);

    private final S3Client s3Client;
    private final String bucketName;
    private final String region;
    private final String publicBaseUrl;

    public S3StorageProvider(
            @Value("${storage.s3.bucket}") String bucketName,
            @Value("${storage.s3.region:ap-south-1}") String region,
            @Value("${storage.s3.access-key:}") String accessKey,
            @Value("${storage.s3.secret-key:}") String secretKey,
            @Value("${storage.s3.endpoint:}") String endpoint,
            @Value("${storage.s3.public-base-url:}") String publicBaseUrl) {
        this.bucketName = bucketName;
        this.region = region;
        this.publicBaseUrl = publicBaseUrl;

        S3ClientBuilder builder = S3Client.builder().region(Region.of(region));
        if (accessKey != null && !accessKey.isBlank() && secretKey != null && !secretKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)));
        } else {
            builder.credentialsProvider(DefaultCredentialsProvider.create());
        }
        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        this.s3Client = builder.build();
    }

    @Override
    public String upload(byte[] bytes, String folderName, String originalFilename, String contentType) {
        String key = buildObjectKey(folderName, originalFilename);
        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .build();

        s3Client.putObject(request, RequestBody.fromBytes(bytes));
        String url = (publicBaseUrl != null && !publicBaseUrl.isBlank())
                ? String.format("%s/%s", publicBaseUrl.replaceAll("/+$", ""), key)
                : String.format("https://%s.s3.%s.amazonaws.com/%s", bucketName, region, key);
        log.debug("Uploaded image to S3: {}", url);
        return url;
    }

    private String buildObjectKey(String folderName, String originalFilename) {
        String safeName = (originalFilename != null && !originalFilename.isBlank())
                ? originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_")
                : "image";
        return "maithil_art/" + folderName + "/" + UUID.randomUUID() + "_" + safeName;
    }
}
