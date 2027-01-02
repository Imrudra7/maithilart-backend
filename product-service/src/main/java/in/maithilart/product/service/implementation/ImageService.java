package in.maithilart.product.service.implementation;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import in.maithilart.product.service.storage.ImageStorageProvider;

@Service
public class ImageService {

    private static final Logger log = LoggerFactory.getLogger(ImageService.class);
    private static final int MAX_DECODE_DIMENSION = 1600;

    private final ImageStorageProvider storageProvider;

    @Value("${maithil.product.image.max-size-bytes:5242880}")
    private long maxImageSizeBytes;

    @Value("${maithil.product.image.allowed-content-types:image/jpeg,image/png,image/webp}")
    private String allowedContentTypes;

    @Value("${maithil.product.image.webp-conversion-enabled:true}")
    private boolean webpConversionEnabled;

    @Value("${maithil.product.image.webp-quality:0.82}")
    private float webpQuality;

    public ImageService(ImageStorageProvider storageProvider) {
        this.storageProvider = storageProvider;
    }

    public String uploadImage(MultipartFile file, String folderName) throws IOException {
        log.debug("uploadImage started: {}", folderName);
        validateImage(file);

        byte[] uploadBytes = file.getBytes();
        String contentType = file.getContentType();
        String filename = file.getOriginalFilename();

        if (webpConversionEnabled && !"image/webp".equalsIgnoreCase(contentType)) {
            byte[] converted = convertToWebp(uploadBytes);
            if (converted != null) {
                log.debug("Converted image to WebP: {} bytes -> {} bytes", uploadBytes.length, converted.length);
                uploadBytes = converted;
                contentType = "image/webp";
                filename = replaceExtensionWithWebp(filename);
            }
        }

        String url = storageProvider.upload(uploadBytes, folderName, filename, contentType);
        log.debug("result: {}", url);
        return url;
    }

    private byte[] convertToWebp(byte[] sourceBytes) {
        try {
            BufferedImage image = readSubsampledImage(sourceBytes);
            if (image == null) {
                return null;
            }

            Iterator<ImageWriter> writers = ImageIO.getImageWritersByMIMEType("image/webp");
            if (!writers.hasNext()) {
                log.warn("No WebP ImageWriter found; uploading original image.");
                return null;
            }

            ImageWriter writer = writers.next();
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
                 ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                writer.setOutput(ios);
                ImageWriteParam writeParam = writer.getDefaultWriteParam();
                if (writeParam.canWriteCompressed()) {
                    writeParam.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    String[] types = writeParam.getCompressionTypes();
                    if (types != null && types.length > 0) {
                        writeParam.setCompressionType(types[0]);
                    }
                    writeParam.setCompressionQuality(Math.max(0.1f, Math.min(1.0f, webpQuality)));
                }
                writer.write(null, new IIOImage(image, null, null), writeParam);
                ios.flush();
                return baos.toByteArray();
            } finally {
                writer.dispose();
            }
        } catch (Throwable ex) {
            log.warn("WebP conversion failed ({}), falling back to original image: {}",
                    ex.getClass().getSimpleName(), ex.getMessage());
            return null;
        }
    }

    private BufferedImage readSubsampledImage(byte[] sourceBytes) throws IOException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(sourceBytes))) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return ImageIO.read(new ByteArrayInputStream(sourceBytes));
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                int maxDim = Math.max(width, height);
                int subsample = 1;
                while (maxDim / subsample > MAX_DECODE_DIMENSION) {
                    subsample++;
                }
                ImageReadParam param = reader.getDefaultReadParam();
                if (subsample > 1) {
                    param.setSourceSubsampling(subsample, subsample, 0, 0);
                }
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private String replaceExtensionWithWebp(String filename) {
        if (filename == null || filename.isBlank()) {
            return "image.webp";
        }
        int dotIndex = filename.lastIndexOf('.');
        return (dotIndex > 0 ? filename.substring(0, dotIndex) : filename) + ".webp";
    }

    private void validateImage(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IOException("Image file is required.");
        }

        if (file.getSize() > maxImageSizeBytes) {
            throw new IOException("Image file size must be less than " + toMb(maxImageSizeBytes) + " MB.");
        }

        String contentType = file.getContentType();
        List<String> allowedTypes = Arrays.stream(allowedContentTypes.split(","))
                .map(String::trim)
                .filter(type -> !type.isBlank())
                .toList();

        if (contentType == null || !allowedTypes.contains(contentType.toLowerCase())) {
            throw new IOException("Only JPG, PNG, and WEBP image files are allowed.");
        }
    }

    private long toMb(long bytes) {
        return bytes / (1024 * 1024);
    }
}
