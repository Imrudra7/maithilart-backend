package in.maithilart.batch.dto.response;

import in.maithilart.common.batch.BatchBeanDescriptor;

import java.util.List;

public class MicroserviceBeansResponse {

    private String serviceId;
    private String displayName;
    private boolean reachable;
    private String errorMessage;
    private List<BatchBeanDescriptor> beans;

    public MicroserviceBeansResponse() {
    }

    public MicroserviceBeansResponse(String serviceId, String displayName, boolean reachable,
                                     String errorMessage, List<BatchBeanDescriptor> beans) {
        this.serviceId = serviceId;
        this.displayName = displayName;
        this.reachable = reachable;
        this.errorMessage = errorMessage;
        this.beans = beans;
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

    public boolean isReachable() {
        return reachable;
    }

    public void setReachable(boolean reachable) {
        this.reachable = reachable;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public List<BatchBeanDescriptor> getBeans() {
        return beans;
    }

    public void setBeans(List<BatchBeanDescriptor> beans) {
        this.beans = beans;
    }
}
