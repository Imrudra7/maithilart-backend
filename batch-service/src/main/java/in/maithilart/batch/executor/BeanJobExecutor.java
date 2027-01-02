package in.maithilart.batch.executor;

import in.maithilart.batch.config.MicroserviceRegistryProperties;
import in.maithilart.batch.config.MicroserviceRegistryProperties.MicroserviceTarget;
import in.maithilart.batch.constant.ExecutionMode;
import in.maithilart.batch.constant.JobType;
import in.maithilart.batch.entity.JobDefinition;
import in.maithilart.batch.entity.JobExecutionRecord;
import in.maithilart.batch.entity.JobStepExecutionRecord;
import in.maithilart.batch.repository.JobStepExecutionRepository;
import in.maithilart.batch.util.ParameterInterpolator;
import in.maithilart.common.batch.BatchBeanExecutionRequest;
import in.maithilart.common.batch.BatchBeanExecutionResponse;
import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.dto.MaithilResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Universal Bean Job Executor.
 * Supports:
 * 1. INTERNAL Mode: Local MaithilBatchJob or reflection-based Spring Bean invocation inside batch-service.
 * 2. REMOTE_HTTP Mode: Authenticated internal microservice invocation (with X-Internal-Secret) or custom webhook.
 */
@Component
public class BeanJobExecutor implements JobExecutor {

    private static final Logger log = LoggerFactory.getLogger(BeanJobExecutor.class);

    private final ApplicationContext applicationContext;
    private final JobStepExecutionRepository stepRepo;
    private final RestTemplate restTemplate;
    private final MicroserviceRegistryProperties microserviceRegistry;

    @Value("${internal.secret}")
    private String internalSecret;

    public BeanJobExecutor(ApplicationContext applicationContext,
                           JobStepExecutionRepository stepRepo,
                           RestTemplate batchRestTemplate,
                           MicroserviceRegistryProperties microserviceRegistry) {
        this.applicationContext = applicationContext;
        this.stepRepo = stepRepo;
        this.restTemplate = batchRestTemplate;
        this.microserviceRegistry = microserviceRegistry;
    }

    @Override
    public JobType getSupportedType() {
        return JobType.BEAN_JOB;
    }

    @Override
    public void execute(JobDefinition job, JobExecutionRecord execution, Map<String, Object> parameters) throws Exception {
        MDC.put("jobId", job.getJobCode());
        MDC.put("executionId", execution.getExecutionId());

        ExecutionMode mode = job.getExecutionMode() != null ? job.getExecutionMode() : ExecutionMode.REMOTE_HTTP;
        log.info("Starting BEAN_JOB [{}] in mode [{}]", job.getJobCode(), mode);

        JobStepExecutionRecord step = JobStepExecutionRecord.builder()
                .jobExecution(execution)
                .stepName("EXECUTE_BEAN_" + mode.name())
                .status("RUNNING")
                .startTime(LocalDateTime.now())
                .readCount(0L)
                .writeCount(0L)
                .filterCount(0L)
                .skipCount(0L)
                .build();
        step = stepRepo.save(step);

        try {
            if (mode == ExecutionMode.INTERNAL) {
                executeInternalBean(job, parameters, step);
            } else {
                executeRemoteHttp(job, execution, parameters, step);
            }

            step.setStatus("COMPLETED");
            step.setEndTime(LocalDateTime.now());
            stepRepo.save(step);

        } catch (Exception e) {
            log.error("BEAN_JOB execution failed: {}", e.getMessage(), e);
            step.setStatus("FAILED");
            step.setEndTime(LocalDateTime.now());
            step.setErrorDetails("Error: " + e.getMessage());
            stepRepo.save(step);
            throw e;
        } finally {
            MDC.remove("jobId");
            MDC.remove("executionId");
        }
    }

    private void executeInternalBean(JobDefinition job, Map<String, Object> parameters, JobStepExecutionRecord step) throws Exception {
        String beanName = job.getBeanName();
        String methodName = job.getMethodName();

        if (beanName == null || beanName.trim().isEmpty()) {
            throw new IllegalArgumentException("beanName must not be empty for INTERNAL BEAN_JOB");
        }

        log.info("Looking up internal Spring bean [{}] for method [{}]", beanName, methodName);
        Object targetBean = applicationContext.getBean(beanName);

        if (targetBean instanceof MaithilBatchJob batchJob) {
            BatchJobExecutionResult result = batchJob.execute(parameters != null ? parameters : Map.of());
            if (result != null && !result.isSuccess()) {
                throw new RuntimeException(result.getMessage() != null ? result.getMessage() : "Internal MaithilBatchJob failed");
            }
            long writes = (result != null && result.getProcessedCount() > 0) ? result.getProcessedCount() : 1L;
            step.setWriteCount(writes);
            log.info("Successfully executed internal MaithilBatchJob [{}]: {}", beanName, result != null ? result.getMessage() : "OK");
            return;
        }

        Method targetMethod = null;
        boolean takesMap = false;

        for (Method m : targetBean.getClass().getMethods()) {
            if (m.getName().equals(methodName)) {
                if (m.getParameterCount() == 1 && Map.class.isAssignableFrom(m.getParameterTypes()[0])) {
                    targetMethod = m;
                    takesMap = true;
                    break;
                } else if (m.getParameterCount() == 0) {
                    targetMethod = m;
                    takesMap = false;
                }
            }
        }

        if (targetMethod == null) {
            throw new NoSuchMethodException("Method '" + methodName + "' not found on bean '" + beanName + "'");
        }

        log.info("Invoking internal method [{}] on bean [{}]", targetMethod.getName(), beanName);
        Object result = takesMap ? targetMethod.invoke(targetBean, parameters) : targetMethod.invoke(targetBean);

        step.setWriteCount(1L);
        log.info("Successfully executed internal bean. Result: {}", result);
    }

    private void executeRemoteHttp(JobDefinition job, JobExecutionRecord execution, Map<String, Object> parameters, JobStepExecutionRecord step) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (internalSecret != null && !internalSecret.isBlank()) {
            headers.set("X-Internal-Secret", internalSecret);
        }
        headers.set("X-Batch-Execution-Id", execution.getExecutionId());
        headers.set("X-Batch-Job-Code", job.getJobCode());

        if (job.getTargetService() != null && !job.getTargetService().isBlank()) {
            MicroserviceTarget target = microserviceRegistry.findByServiceId(job.getTargetService())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown targetService: " + job.getTargetService()));

            if (job.getBeanName() == null || job.getBeanName().isBlank()) {
                throw new IllegalArgumentException("beanName is required when targetService is specified");
            }

            String executeUrl = target.buildExecuteUrl();
            log.info("Invoking microservice [{}] bean [{}] at [{}]", target.getServiceId(), job.getBeanName(), executeUrl);

            BatchBeanExecutionRequest requestPayload = new BatchBeanExecutionRequest(
                    job.getJobCode(),
                    execution.getExecutionId(),
                    job.getBeanName().trim(),
                    parameters
            );

            ResponseEntity<MaithilResponse<BatchBeanExecutionResponse>> response = restTemplate.exchange(
                    executeUrl,
                    HttpMethod.POST,
                    new HttpEntity<>(requestPayload, headers),
                    new ParameterizedTypeReference<>() {}
            );

            BatchBeanExecutionResponse beanResponse = response.getBody() != null ? response.getBody().getData() : null;
            if (!response.getStatusCode().is2xxSuccessful() || (beanResponse != null && !beanResponse.isSuccess())) {
                String msg = beanResponse != null ? beanResponse.getMessage() : "HTTP " + response.getStatusCode();
                throw new RuntimeException("Microservice bean execution failed: " + msg);
            }

            long writes = (beanResponse != null && beanResponse.getProcessedCount() > 0)
                    ? beanResponse.getProcessedCount()
                    : 1L;
            step.setWriteCount(writes);
            if (beanResponse != null) {
                if (beanResponse.getMessage() != null && !beanResponse.getMessage().isBlank()) {
                    execution.setExitMessage(beanResponse.getMessage());
                }
                try {
                    execution.setResultSnapshot(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(beanResponse));
                } catch (Exception ignored) {
                }
            }
            log.info("Microservice [{}] bean [{}] executed successfully: {}",
                    target.getServiceId(), job.getBeanName(), beanResponse != null ? beanResponse.getMessage() : "OK");
            return;
        }

        String endpoint = job.getTargetEndpoint();
        if (endpoint == null || endpoint.trim().isEmpty()) {
            throw new IllegalArgumentException("targetService or targetEndpoint is required for REMOTE_HTTP BEAN_JOB");
        }

        String resolvedEndpoint = ParameterInterpolator.interpolate(endpoint, parameters);
        log.info("Invoking remote webhook endpoint: [{}] via HTTP [{}]", resolvedEndpoint, job.getHttpMethod());

        Map<String, Object> payload = new HashMap<>();
        payload.put("jobCode", job.getJobCode());
        payload.put("executionId", execution.getExecutionId());
        payload.put("beanName", job.getBeanName());
        payload.put("parameters", parameters);

        HttpEntity<Map<String, Object>> requestEntity = new HttpEntity<>(payload, headers);
        HttpMethod httpMethod = HttpMethod.valueOf(job.getHttpMethod() != null ? job.getHttpMethod().toUpperCase() : "POST");

        ResponseEntity<String> response = restTemplate.exchange(resolvedEndpoint, httpMethod, requestEntity, String.class);
        log.info("Remote microservice responded with status: [{}]", response.getStatusCode());

        if (response.getStatusCode().is2xxSuccessful()) {
            step.setWriteCount(1L);
            log.info("Remote microservice execution successful: {}", response.getBody());
        } else {
            throw new RuntimeException("Remote endpoint failed with HTTP " + response.getStatusCode() + ": " + response.getBody());
        }
    }
}
