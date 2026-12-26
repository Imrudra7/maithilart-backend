package in.maithilart.product.service.storage;

import java.io.IOException;

public interface ImageStorageProvider {

    String upload(byte[] bytes, String folderName, String originalFilename, String contentType) throws IOException;
}
