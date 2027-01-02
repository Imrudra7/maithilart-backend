package in.maithilart.batch.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.maithilart.batch.constant.ExecutionStatus;
import in.maithilart.batch.constant.TriggerType;
import in.maithilart.batch.dto.response.JobExecutionResponse;
import in.maithilart.batch.dto.response.JobStepExecutionResponse;
import in.maithilart.batch.entity.JobDefinition;
import in.maithilart.batch.entity.JobExecutionRecord;
import in.maithilart.batch.entity.JobParameter;
import in.maithilart.batch.exception.BatchServiceException;
import in.maithilart.batch.exception.JobConflictException;
import in.maithilart.batch.exception.ResourceNotFoundException;
import in.maithilart.batch.executor.JobExecutor;
import in.maithilart.batch.executor.JobExecutorFactory;
import in.maithilart.batch.repository.JobDefinitionRepository;
import in.maithilart.batch.repository.JobExecutionRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

@Service
public class JobExecutionService {

    private static final Logger log = LoggerFactory.getLogger(JobExecutionService.class);

    private final JobDefinitionRepository jobDefRepo;
    private final JobExecutionRepository jobExecRepo;
    private final JobExecutorFactory executorFactory;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;
    private final Executor taskExecutor;
    private final ConcurrentHashMap<Long, String> activeJobRuns = new ConcurrentHashMap<>();

    public JobExecutionService(JobDefinitionRepository jobDefRepo,
                               JobExecutionRepository jobExecRepo,
                               JobExecutorFactory executorFactory,
                               ObjectMapper objectMapper,
                               PlatformTransactionManager transactionManager,
                               @Qualifier("applicationTaskExecutor") Executor taskExecutor) {
        this.jobDefRepo = jobDefRepo;
        this.jobExecRepo = jobExecRepo;
        this.executorFactory = executorFactory;
        this.objectMapper = objectMapper;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.taskExecutor = taskExecutor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverStaleRunningExecutions() {
        txTemplate.executeWithoutResult(status -> {
            List<JobExecutionRecord> staleRuns = jobExecRepo.findByStatus(ExecutionStatus.RUNNING);
            if (!staleRuns.isEmpty()) {
                LocalDateTime now = LocalDateTime.now();
                for (JobExecutionRecord r : staleRuns) {
                    r.setStatus(ExecutionStatus.FAILED);
                    r.setEndTime(now);
                    r.setExitCode(1);
                    r.setExitMessage("Marked FAILED automatically on service startup (previous execution interrupted)");
                    jobExecRepo.save(r);
                }
                log.warn("Recovered {} stale RUNNING execution(s) from previous instance on startup.", staleRuns.size());
            }
        });
    }

    public boolean isJobRunning(Long jobDefId) {
        if (jobDefId == null) return false;
        if (activeJobRuns.containsKey(jobDefId)) return true;
        return jobExecRepo.findFirstByJobDefinitionIdAndStatusOrderByCreatedAtDesc(jobDefId, ExecutionStatus.RUNNING).isPresent();
    }

    /**
     * Triggers job execution asynchronously, immediately committing the RUNNING record
     * and returning its execution metadata before running the workload in the background.
     */
    public JobExecutionRecord triggerJobAsync(Long jobDefId, Map<String, Object> overrideParams, TriggerType triggerType, String executedBy) {
        RunInitContext ctx = claimAndInitializeRun(jobDefId, overrideParams, triggerType, executedBy);
        taskExecutor.execute(() -> executeClaimedRun(ctx));
        return ctx.execRecord();
    }

    /**
     * Triggers job execution (can run asynchronously for UI non-blocking response).
     */
    @Async
    public CompletableFuture<JobExecutionRecord> executeJobAsync(Long jobDefId, Map<String, Object> runtimeParams, TriggerType triggerType, String executedBy) {
        JobExecutionRecord record = executeJob(jobDefId, runtimeParams, triggerType, executedBy);
        return CompletableFuture.completedFuture(record);
    }

    public JobExecutionRecord executeJob(Long jobDefId, Map<String, Object> overrideParams, TriggerType triggerType, String executedBy) {
        RunInitContext ctx = claimAndInitializeRun(jobDefId, overrideParams, triggerType, executedBy);
        return executeClaimedRun(ctx);
    }

    private RunInitContext claimAndInitializeRun(Long jobDefId, Map<String, Object> overrideParams, TriggerType triggerType, String executedBy) {
        String execId = "EXEC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        String existing = activeJobRuns.putIfAbsent(jobDefId, execId);
        if (existing != null) {
            throw new JobConflictException("Job is already RUNNING (Execution ID: " + existing + "). Please wait for it to finish.");
        }

        try {
            return txTemplate.execute(status -> {
                JobDefinition job = jobDefRepo.findById(jobDefId)
                        .orElseThrow(() -> new ResourceNotFoundException("JobDefinition not found with ID: " + jobDefId));

                if (!"ACTIVE".equalsIgnoreCase(job.getStatus())) {
                    throw new BatchServiceException("Cannot run Job [" + job.getJobCode() + "] because its status is " + job.getStatus());
                }

                Optional<JobExecutionRecord> dbRunning = jobExecRepo
                        .findFirstByJobDefinitionIdAndStatusOrderByCreatedAtDesc(jobDefId, ExecutionStatus.RUNNING);
                if (dbRunning.isPresent()) {
                    throw new JobConflictException("Job [" + job.getJobCode() + "] already has a RUNNING execution: " + dbRunning.get().getExecutionId());
                }

                // Initialize lazy associations needed by executors outside this transaction
                if (job.getTargetDataSource() != null) {
                    job.getTargetDataSource().getDsCode();
                }

                Map<String, Object> finalParams = new HashMap<>();
                if (job.getParameters() != null) {
                    for (JobParameter p : job.getParameters()) {
                        finalParams.put(p.getParamKey(), p.getParamValue());
                    }
                }
                if (overrideParams != null) {
                    finalParams.putAll(overrideParams);
                }

                String paramJson = "{}";
                try {
                    paramJson = objectMapper.writeValueAsString(finalParams);
                } catch (JsonProcessingException e) {
                    log.warn("Could not serialize parameters to JSON: {}", e.getMessage());
                }

                JobExecutionRecord execRecord = JobExecutionRecord.builder()
                        .executionId(execId)
                        .jobDefinition(job)
                        .triggerType(triggerType != null ? triggerType : TriggerType.MANUAL)
                        .status(ExecutionStatus.RUNNING)
                        .startTime(LocalDateTime.now())
                        .runtimeParameters(paramJson)
                        .executedBy(executedBy != null ? executedBy : "SYSTEM")
                        .build();

                execRecord = jobExecRepo.save(execRecord);
                log.info("Job [{}] execution initialized with ID [{}] triggered by [{}]", job.getJobCode(), execId, triggerType);
                return new RunInitContext(job, execRecord, finalParams);
            });
        } catch (RuntimeException ex) {
            activeJobRuns.remove(jobDefId, execId);
            throw ex;
        }
    }

    private JobExecutionRecord executeClaimedRun(RunInitContext ctx) {
        JobDefinition job = ctx.job();
        JobExecutionRecord execRecord = ctx.execRecord();
        String execId = execRecord.getExecutionId();

        MDC.put("jobId", job.getJobCode());
        MDC.put("executionId", execId);
        long startMs = System.currentTimeMillis();

        try {
            JobExecutor executor = executorFactory.getExecutor(job.getJobType());
            executor.execute(job, execRecord, ctx.finalParams());

            long duration = System.currentTimeMillis() - startMs;
            execRecord.setStatus(ExecutionStatus.COMPLETED);
            execRecord.setEndTime(LocalDateTime.now());
            execRecord.setDurationMs(duration);
            execRecord.setExitCode(0);
            if (execRecord.getExitMessage() == null || execRecord.getExitMessage().isBlank()) {
                execRecord.setExitMessage("Job completed successfully in " + duration + " ms");
            }
            log.info("Job [{}] execution [{}] COMPLETED successfully in {} ms", job.getJobCode(), execId, duration);

        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startMs;
            execRecord.setStatus(ExecutionStatus.FAILED);
            execRecord.setEndTime(LocalDateTime.now());
            execRecord.setDurationMs(duration);
            execRecord.setExitCode(1);
            execRecord.setExitMessage("Job failed: " + e.getMessage());
            log.error("Job [{}] execution [{}] FAILED after {} ms: {}", job.getJobCode(), execId, duration, e.getMessage(), e);
        } finally {
            try {
                final JobExecutionRecord toSave = execRecord;
                execRecord = txTemplate.execute(status -> jobExecRepo.save(toSave));
            } finally {
                activeJobRuns.remove(job.getId(), execId);
                MDC.remove("jobId");
                MDC.remove("executionId");
            }
        }
        return execRecord;
    }

    private record RunInitContext(JobDefinition job, JobExecutionRecord execRecord, Map<String, Object> finalParams) {}

    @Transactional(readOnly = true)
    public Page<JobExecutionResponse> getExecutionHistory(Long jobDefId,
                                                        ExecutionStatus status,
                                                        TriggerType triggerType,
                                                        String search,
                                                        String sortBy,
                                                        String sortDir,
                                                        Pageable pageable) {
        int safePage = pageable != null ? Math.max(0, pageable.getPageNumber()) : 0;
        int requestedSize = pageable != null ? pageable.getPageSize() : 10;
        int safeSize = Math.min(Math.max(requestedSize, 1), 100);

        String resolvedSortBy = (sortBy != null && !sortBy.isBlank()) ? sortBy.trim() : "startTime";
        String resolvedSortDir = (sortDir != null && !sortDir.isBlank()) ? sortDir.trim() : "desc";
        if (pageable != null && pageable.getSort().isSorted()) {
            var firstOrder = pageable.getSort().iterator().next();
            resolvedSortBy = firstOrder.getProperty();
            resolvedSortDir = firstOrder.isAscending() ? "asc" : "desc";
        }

        final String finalSortBy = resolvedSortBy;
        final boolean asc = !"desc".equalsIgnoreCase(resolvedSortDir);
        final String cleanSearch = (search != null && !search.trim().isEmpty()) ? search.trim().toLowerCase(Locale.ROOT) : null;

        Specification<JobExecutionRecord> spec = (root, query, cb) -> {
            Join<JobExecutionRecord, JobDefinition> jobJoin = root.join("jobDefinition", JoinType.INNER);
            List<Predicate> predicates = new ArrayList<>();

            if (jobDefId != null) {
                predicates.add(cb.equal(jobJoin.get("id"), jobDefId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (triggerType != null) {
                predicates.add(cb.equal(root.get("triggerType"), triggerType));
            }
            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("executionId"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(jobJoin.get("jobCode"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(jobJoin.get("jobName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("executedBy"), "")), pattern)
                ));
            }

            boolean isCountQuery = query == null
                    || Long.class.equals(query.getResultType())
                    || long.class.equals(query.getResultType());
            if (!isCountQuery) {
                List<Order> orders = new ArrayList<>();
                switch (finalSortBy.toLowerCase(Locale.ROOT)) {
                    case "executionid" -> orders.add(asc ? cb.asc(root.get("executionId")) : cb.desc(root.get("executionId")));
                    case "jobcode" -> orders.add(asc ? cb.asc(cb.lower(jobJoin.get("jobCode"))) : cb.desc(cb.lower(jobJoin.get("jobCode"))));
                    case "triggertype", "trigger" -> orders.add(asc ? cb.asc(root.get("triggerType")) : cb.desc(root.get("triggerType")));
                    case "status" -> orders.add(asc ? cb.asc(root.get("status")) : cb.desc(root.get("status")));
                    case "durationms", "duration" -> orders.add(asc ? cb.asc(cb.coalesce(root.get("durationMs"), -1L)) : cb.desc(cb.coalesce(root.get("durationMs"), -1L)));
                    case "executedby" -> orders.add(asc ? cb.asc(cb.lower(cb.coalesce(root.get("executedBy"), ""))) : cb.desc(cb.lower(cb.coalesce(root.get("executedBy"), ""))));
                    case "createdat" -> orders.add(asc ? cb.asc(root.get("createdAt")) : cb.desc(root.get("createdAt")));
                    default -> orders.add(asc ? cb.asc(cb.coalesce(root.get("startTime"), root.get("createdAt"))) : cb.desc(cb.coalesce(root.get("startTime"), root.get("createdAt"))));
                }
                orders.add(cb.desc(root.get("id")));
                query.orderBy(orders);
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<JobExecutionRecord> page = jobExecRepo.findAll(spec, PageRequest.of(safePage, safeSize));
        return page.map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public JobExecutionResponse getExecutionDetail(String executionId) {
        JobExecutionRecord record = jobExecRepo.findByExecutionId(executionId)
                .orElseThrow(() -> new ResourceNotFoundException("Execution record not found for: " + executionId));
        return mapToResponse(record);
    }

    public JobExecutionResponse mapToResponse(JobExecutionRecord record) {
        JobExecutionResponse res = JobExecutionResponse.builder()
                .id(record.getId())
                .executionId(record.getExecutionId())
                .jobDefinitionId(record.getJobDefinition().getId())
                .jobCode(record.getJobDefinition().getJobCode())
                .jobName(record.getJobDefinition().getJobName())
                .triggerType(record.getTriggerType())
                .status(record.getStatus())
                .startTime(record.getStartTime())
                .endTime(record.getEndTime())
                .durationMs(record.getDurationMs())
                .runtimeParameters(record.getRuntimeParameters())
                .exitCode(record.getExitCode())
                .exitMessage(record.getExitMessage())
                .executedBy(record.getExecutedBy())
                .steps(record.getSteps() != null ? record.getSteps().stream().map(s -> JobStepExecutionResponse.builder()
                        .id(s.getId())
                        .stepName(s.getStepName())
                        .status(s.getStatus())
                        .readCount(s.getReadCount())
                        .writeCount(s.getWriteCount())
                        .filterCount(s.getFilterCount())
                        .skipCount(s.getSkipCount())
                        .startTime(s.getStartTime())
                        .endTime(s.getEndTime())
                        .errorDetails(s.getErrorDetails())
                        .build()).toList() : null)
                .createdAt(record.getCreatedAt())
                .build();
        res.setResultSnapshot(record.getResultSnapshot());
        return res;
    }
}
