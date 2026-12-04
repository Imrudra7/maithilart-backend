package in.maithilart.batch.service;

import in.maithilart.batch.config.MicroserviceRegistryProperties;
import in.maithilart.batch.config.MicroserviceRegistryProperties.MicroserviceTarget;
import in.maithilart.batch.dto.response.MicroserviceBeansResponse;
import in.maithilart.batch.dto.response.MicroserviceInfoResponse;
import in.maithilart.batch.exception.ResourceNotFoundException;
import in.maithilart.common.batch.BatchBeanDescriptor;
import in.maithilart.common.dto.MaithilResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.List;

@Service
public class MicroserviceDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(MicroserviceDiscoveryService.class);

    private final MicroserviceRegistryProperties registry;
    private final RestTemplate restTemplate;

    @Value("${internal.secret}")
    private String internalSecret;

    public MicroserviceDiscoveryService(MicroserviceRegistryProperties registry, RestTemplate batchRestTemplate) {
        this.registry = registry;
        this.restTemplate = batchRestTemplate;
    }

    public List<MicroserviceInfoResponse> listMicroservices() {
        return registry.getServices().stream()
                .map(s -> new MicroserviceInfoResponse(
                        s.getServiceId(),
                        s.getDisplayName(),
                        s.getBaseUrl(),
                        s.getInternalPath(),
                        s.buildExecuteUrl()))
                .toList();
    }

    public MicroserviceBeansResponse discoverBeans(String serviceId) {
        MicroserviceTarget target = registry.findByServiceId(serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Unknown microservice: " + serviceId));

        String beansUrl = target.buildBeansUrl();
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Internal-Secret", internalSecret);

        try {
            ResponseEntity<MaithilResponse<List<BatchBeanDescriptor>>> response = restTemplate.exchange(
                    beansUrl,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    new ParameterizedTypeReference<>() {}
            );

            List<BatchBeanDescriptor> beans = response.getBody() != null && response.getBody().getData() != null
                    ? response.getBody().getData()
                    : Collections.emptyList();

            return new MicroserviceBeansResponse(
                    target.getServiceId(),
                    target.getDisplayName(),
                    true,
                    null,
                    beans
            );
        } catch (Exception ex) {
            log.warn("Unable to discover batch beans from [{}] at [{}]: {}",
                    target.getServiceId(), beansUrl, ex.getMessage());
            return new MicroserviceBeansResponse(
                    target.getServiceId(),
                    target.getDisplayName(),
                    false,
                    "Service unreachable (" + target.getBaseUrl() + "): " + ex.getMessage(),
                    Collections.emptyList()
            );
        }
    }
}
