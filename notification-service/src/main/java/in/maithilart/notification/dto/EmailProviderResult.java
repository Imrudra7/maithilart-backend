package in.maithilart.notification.dto;

public class EmailProviderResult {

    private String providerMessageId;

    public EmailProviderResult(String providerMessageId) {
        this.providerMessageId = providerMessageId;
    }

    public String getProviderMessageId() {
        return providerMessageId;
    }
}
