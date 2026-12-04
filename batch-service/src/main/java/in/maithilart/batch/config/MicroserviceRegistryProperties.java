package in.maithilart.batch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Configuration
@ConfigurationProperties(prefix = "batch.microservices")
public class MicroserviceRegistryProperties {

    private List<MicroserviceTarget> services = new ArrayList<>();

    public List<MicroserviceTarget> getServices() {
        return services;
    }

    public void setServices(List<MicroserviceTarget> services) {
        this.services = services != null ? services : new ArrayList<>();
    }

    public Optional<MicroserviceTarget> findByServiceId(String serviceId) {
        if (serviceId == null || serviceId.isBlank()) {
            return Optional.empty();
        }
        String normalized = serviceId.trim();
        return services.stream()
                .filter(s -> normalized.equalsIgnoreCase(s.getServiceId()))
                .findFirst();
    }

    public static class MicroserviceTarget {
        private String serviceId;
        private String displayName;
        private String baseUrl;
        private String internalPath;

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

        public String buildBaseInternalUrl() {
            String cleanBase = baseUrl != null ? baseUrl.trim().replaceAll("/+$", "") : "";
            String cleanPath = internalPath != null ? internalPath.trim() : "";
            if (!cleanPath.isEmpty() && !cleanPath.startsWith("/")) {
                cleanPath = "/" + cleanPath;
            }
            cleanPath = cleanPath.replaceAll("/+$", "");
            return cleanBase + cleanPath;
        }

        public String buildBeansUrl() {
            return buildBaseInternalUrl() + "/beans";
        }

        public String buildExecuteUrl() {
            return buildBaseInternalUrl() + "/execute";
        }
    }
}
