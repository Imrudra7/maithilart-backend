package in.maithilart.batch.service;

import in.maithilart.batch.config.MicroserviceRegistryProperties;
import in.maithilart.batch.config.MicroserviceRegistryProperties.MicroserviceTarget;
import in.maithilart.batch.dto.response.MicroserviceBeansResponse;
import in.maithilart.batch.dto.response.MicroserviceInfoResponse;
import in.maithilart.batch.exception.ResourceNotFoundException;
import in.maithilart.common.batch.BatchBeanDescriptor;
import in.maithilart.common.concurrency.MaithilAsyncUtils;
import in.maithilart.common.dto.MaithilResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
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
import java.util.concurrent.Executor;

@Service
public class MicroserviceDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(MicroserviceDiscoveryService.class);

    private final MicroserviceRegistryProperties registry;
    private final RestTemplate restTemplate;
    private final Executor httpIoExecutor;

    @Value("${internal.secret}")
    private String internalSecret;

    @Autowired
    public MicroserviceDiscoveryService(MicroserviceRegistryProperties registry,
                                        RestTemplate batchRestTemplate,
                                        @Qualifier("maithilHttpIoExecutor") Executor httpIoExecutor) {
        this.registry = registry;
        this.restTemplate = batchRestTemplate;
        this.httpIoExecutor = httpIoExecutor != null ? httpIoExecutor : Runnable::run;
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

    public List<MicroserviceBeansResponse> discoverAllBeans() {
        List<MicroserviceTarget> targets = registry.getServices();
        List<MaithilAsyncUtils.TaskOutcome<MicroserviceTarget, MicroserviceBeansResponse>> outcomes =
                MaithilAsyncUtils.fanOutCollect(
                        targets,
                        target -> discoverBeans(target.getServiceId()),
                        httpIoExecutor,
                        6000L
                );
        return outcomes.stream()
                .map(outcome -> {
                    if (outcome.isSuccess() && outcome.result() != null) {
                        return outcome.result();
                    }
                    MicroserviceTarget target = outcome.item();
                    String errMsg = outcome.error() != null ? outcome.error().getMessage() : "Discovery timed out";
                    return new MicroserviceBeansResponse(
                            target.getServiceId(),
                            target.getDisplayName(),
                            false,
                            errMsg,
                            Collections.emptyList()
                    );
                })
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
