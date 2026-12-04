package in.maithilart.batch.dto.response;

public class MicroserviceInfoResponse {

    private String serviceId;
    private String displayName;
    private String baseUrl;
    private String internalPath;
    private String executeEndpoint;

    public MicroserviceInfoResponse() {
    }

    public MicroserviceInfoResponse(String serviceId, String displayName, String baseUrl,
                                    String internalPath, String executeEndpoint) {
        this.serviceId = serviceId;
        this.displayName = displayName;
        this.baseUrl = baseUrl;
        this.internalPath = internalPath;
        this.executeEndpoint = executeEndpoint;
    }

    public String getServiceId() {
        return serviceId;
    }

    public void setServiceId(String serviceId) {
        this.serviceId = serviceId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getInternalPath() {
        return internalPath;
    }

    public void setInternalPath(String internalPath) {
        this.internalPath = internalPath;
    }

    public String getExecuteEndpoint() {
        return executeEndpoint;
    }

    public void setExecuteEndpoint(String executeEndpoint) {
        this.executeEndpoint = executeEndpoint;
    }
}
