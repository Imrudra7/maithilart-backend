package in.maithilart.batch.service;

import in.maithilart.batch.config.MicroserviceRegistryProperties;
import in.maithilart.batch.config.MicroserviceRegistryProperties.MicroserviceTarget;
import in.maithilart.batch.constant.DataSourceMode;
import in.maithilart.batch.constant.ExecutionMode;
import in.maithilart.batch.constant.ExecutionStatus;
import in.maithilart.batch.constant.JobType;
import in.maithilart.batch.dto.request.JobDefinitionRequest;
import in.maithilart.batch.dto.request.JobScheduleRequest;
import in.maithilart.batch.dto.request.QueryVerificationRequest;
import in.maithilart.batch.dto.response.JobDefinitionResponse;
import in.maithilart.batch.dto.response.JobScheduleResponse;
import in.maithilart.batch.dto.response.JobSummaryResponse;
import in.maithilart.batch.dto.response.QueryVerificationResponse;
import in.maithilart.batch.engine.QueryCreatorEngine;
import in.maithilart.batch.entity.DataSourceRegistry;
import in.maithilart.batch.entity.JobDefinition;
import in.maithilart.batch.entity.JobExecutionRecord;
import in.maithilart.batch.entity.JobParameter;
import in.maithilart.batch.entity.JobSchedule;
import in.maithilart.batch.exception.BatchServiceException;
import in.maithilart.batch.exception.JobConflictException;
import in.maithilart.batch.exception.ResourceNotFoundException;
import in.maithilart.batch.repository.DataSourceRegistryRepository;
import in.maithilart.batch.repository.JobDefinitionRepository;
import in.maithilart.batch.repository.JobExecutionRepository;
import in.maithilart.batch.repository.JobScheduleRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

@Service
public class JobDefinitionService {

    private static final Logger log = LoggerFactory.getLogger(JobDefinitionService.class);

    private final JobDefinitionRepository jobRepo;
    private final JobScheduleRepository scheduleRepo;
    private final DataSourceRegistryRepository dsRepo;
    private final JobExecutionRepository jobExecRepo;
    private final DynamicSchedulerService schedulerService;
    private final QueryCreatorEngine queryEngine;
    private final MicroserviceRegistryProperties microserviceRegistry;
    private final Executor dbReadExecutor;

    @PersistenceContext
    private EntityManager entityManager;

    public JobDefinitionService(JobDefinitionRepository jobRepo,
                                JobScheduleRepository scheduleRepo,
                                DataSourceRegistryRepository dsRepo,
                                JobExecutionRepository jobExecRepo,
                                DynamicSchedulerService schedulerService,
                                QueryCreatorEngine queryEngine,
                                MicroserviceRegistryProperties microserviceRegistry) {
        this(jobRepo, scheduleRepo, dsRepo, jobExecRepo, schedulerService, queryEngine, microserviceRegistry,
                Runnable::run);
    }

    @Autowired
    public JobDefinitionService(JobDefinitionRepository jobRepo,
                                JobScheduleRepository scheduleRepo,
                                DataSourceRegistryRepository dsRepo,
                                JobExecutionRepository jobExecRepo,
                                DynamicSchedulerService schedulerService,
                                QueryCreatorEngine queryEngine,
                                MicroserviceRegistryProperties microserviceRegistry,
                                @Qualifier("maithilDbReadExecutor") Executor dbReadExecutor) {
        this.jobRepo = jobRepo;
        this.scheduleRepo = scheduleRepo;
        this.dsRepo = dsRepo;
        this.jobExecRepo = jobExecRepo;
        this.schedulerService = schedulerService;
        this.queryEngine = queryEngine;
        this.microserviceRegistry = microserviceRegistry;
        this.dbReadExecutor = dbReadExecutor != null ? dbReadExecutor : Runnable::run;
    }

    /**
     * Preview and verify a query without saving.
     */
    public QueryVerificationResponse verifyQuery(QueryVerificationRequest request) {
        return queryEngine.verifyQuery(request);
    }

    @Transactional
    public JobDefinitionResponse createJob(JobDefinitionRequest request) {
        log.info("Creating new Batch Job: code [{}], type [{}]", request.getJobCode(), request.getJobType());

        if (jobRepo.existsByJobCode(request.getJobCode())) {
            throw new BatchServiceException("Job with code '" + request.getJobCode() + "' already exists!");
        }

        resolveAndValidateBeanJobTarget(request);

        DataSourceRegistry dsRegistry = null;
        if (request.getDatasourceMode() == DataSourceMode.EXTERNAL_DB && request.getTargetDataSourceId() != null) {
            dsRegistry = dsRepo.findById(request.getTargetDataSourceId())
                    .orElseThrow(() -> new ResourceNotFoundException("Target DataSource not found with ID: " + request.getTargetDataSourceId()));
        }

        String rawQuery = request.getRawQuerySql() != null ? request.getRawQuerySql() : request.getQuerySql();
        String processedQuery = rawQuery;
        String serializedParams = null;
        boolean isVerified = false;
        String verificationDetails = null;

        // Process QUERY_JOB through QueryCreatorEngine
        if (request.getJobType() == JobType.QUERY_JOB && rawQuery != null && !rawQuery.trim().isEmpty()) {
            processedQuery = queryEngine.compileQuery(rawQuery, request.getPositionalParameters(), request.getIndexedParameters());

            Object rawInputs = request.getPositionalParameters() != null ? request.getPositionalParameters() : request.getIndexedParameters();
            serializedParams = queryEngine.serializeParameters(rawInputs);

            if (Boolean.TRUE.equals(request.getVerifyBeforeSave())) {
                QueryVerificationRequest vReq = QueryVerificationRequest.builder()
                        .rawQuerySql(rawQuery)
                        .positionalParameters(request.getPositionalParameters())
                        .indexedParameters(request.getIndexedParameters())
                        .datasourceMode(request.getDatasourceMode())
                        .targetSchema(request.getTargetSchema())
                        .targetDataSourceId(request.getTargetDataSourceId())
                        .build();

                QueryVerificationResponse vResp = queryEngine.verifyQuery(vReq);
                isVerified = vResp.isValid();
                verificationDetails = vResp.getMessage() + (vResp.getExecutionPlan() != null ? "\nPlan:\n" + vResp.getExecutionPlan() : "");

                if (Boolean.TRUE.equals(request.getStrictVerification()) && !isVerified) {
                    throw new BatchServiceException("Strict Query Verification Failed: " + vResp.getMessage());
                }
            }
        }

        JobDefinition job = JobDefinition.builder()
                .jobCode(request.getJobCode().trim())
                .jobName(request.getJobName().trim())
                .jobType(request.getJobType())
                .datasourceMode(request.getDatasourceMode() != null ? request.getDatasourceMode() : DataSourceMode.PRIMARY_DB)
                .targetSchema(request.getTargetSchema())
                .targetDataSource(dsRegistry)
                .rawQuerySql(rawQuery)
                .queryParametersInput(serializedParams)
                .processedQuerySql(processedQuery)
                .querySql(processedQuery)
                .isVerified(isVerified)
                .verificationDetails(verificationDetails)
                .queryType(request.getQueryType())
                .targetWriteTable(request.getTargetWriteTable())
                .chunkSize(request.getChunkSize() != null ? request.getChunkSize() : 500)
                .executionMode(request.getExecutionMode())
                .targetService(request.getTargetService() != null && !request.getTargetService().isBlank() ? request.getTargetService().trim() : null)
                .beanName(request.getBeanName() != null ? request.getBeanName().trim() : null)
                .methodName(request.getMethodName())
                .targetEndpoint(request.getTargetEndpoint())
                .httpMethod(request.getHttpMethod() != null ? request.getHttpMethod() : "POST")
                .retryLimit(request.getRetryLimit() != null ? request.getRetryLimit() : 3)
                .timeoutSeconds(request.getTimeoutSeconds() != null ? request.getTimeoutSeconds() : 300)
                .status(request.getStatus() != null ? request.getStatus().toUpperCase() : "ACTIVE")
                .description(request.getDescription())
                .build();

        // Add parameters
        if (request.getDefaultParameters() != null) {
            for (Map.Entry<String, Object> entry : request.getDefaultParameters().entrySet()) {
                job.addParameter(JobParameter.builder()
                        .paramKey(entry.getKey())
                        .paramValue(entry.getValue() != null ? String.valueOf(entry.getValue()) : null)
                        .paramType("STRING")
                        .build());
            }
        }

        // Add schedule if specified
        if (request.getSchedule() != null && request.getSchedule().getCronExpression() != null) {
            JobScheduleRequest sReq = request.getSchedule();
            JobSchedule schedule = JobSchedule.builder()
                    .cronExpression(sReq.getCronExpression())
                    .timeZone(sReq.getTimeZone() != null ? sReq.getTimeZone() : "UTC")
                    .isEnabled(sReq.getIsEnabled() != null ? sReq.getIsEnabled() : true)
                    .startDate(sReq.getStartDate())
                    .endDate(sReq.getEndDate())
                    .build();
            job.setSchedule(schedule);
        }

        job = jobRepo.save(job);
        log.info("Saved JobDefinition with ID: {}, isVerified: {}", job.getId(), job.getIsVerified());

        if (job.getSchedule() != null && Boolean.TRUE.equals(job.getSchedule().getIsEnabled())) {
            schedulerService.scheduleJob(job.getSchedule());
        }

        return mapToResponse(job);
    }

    @Transactional
    public JobDefinitionResponse updateJob(Long id, JobDefinitionRequest request) {
        JobDefinition job = jobRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("JobDefinition not found with ID: " + id));

        log.info("Updating JobDefinition [{}] (v{})", job.getJobCode(), job.getVersion());

        if (request.getVersion() != null && job.getVersion() != null
                && !Objects.equals(request.getVersion(), job.getVersion())) {
            throw new JobConflictException("Job [" + job.getJobCode() + "] was modified by another session (expected v"
                    + request.getVersion() + ", current v" + job.getVersion() + "). Please reload and try again.");
        }

        resolveAndValidateBeanJobTarget(request);

        Optional<JobExecutionRecord> runningOpt = jobExecRepo
                .findFirstByJobDefinitionIdAndStatusOrderByCreatedAtDesc(id, ExecutionStatus.RUNNING);

        if (runningOpt.isPresent()) {
            String execId = runningOpt.get().getExecutionId();
            if (hasStructuralChanges(job, request)) {
                throw new JobConflictException("Job [" + job.getJobCode() + "] is currently RUNNING (" + execId
                        + "). Structural fields (type, target service/bean, SQL, or pausing status) cannot be changed until this execution finishes.");
            }
            if (!Boolean.TRUE.equals(request.getApplyToNextRun())) {
                throw new JobConflictException("Job [" + job.getJobCode() + "] is currently RUNNING (" + execId
                        + "). Confirm 'Apply edits to future runs' to update metadata, parameters, or schedule safely.");
            }
        }

        job.setJobName(request.getJobName().trim());
        job.setJobType(request.getJobType());

        if (request.getJobType() == JobType.QUERY_JOB) {
            job.setDatasourceMode(request.getDatasourceMode() != null ? request.getDatasourceMode() : DataSourceMode.PRIMARY_DB);
            job.setTargetSchema(trimOrNull(request.getTargetSchema()));
            job.setQueryType(request.getQueryType() != null ? request.getQueryType() : job.getQueryType());
            job.setTargetWriteTable(trimOrNull(request.getTargetWriteTable()));
            job.setChunkSize(request.getChunkSize() != null ? request.getChunkSize() : (job.getChunkSize() != null ? job.getChunkSize() : 500));

            String rawQuery = request.getRawQuerySql() != null ? request.getRawQuerySql() : request.getQuerySql();
            if (rawQuery != null && !rawQuery.trim().isEmpty()) {
                String processedQuery = queryEngine.compileQuery(rawQuery, request.getPositionalParameters(), request.getIndexedParameters());
                Object rawInputs = request.getPositionalParameters() != null ? request.getPositionalParameters() : request.getIndexedParameters();

                job.setRawQuerySql(rawQuery);
                job.setQueryParametersInput(queryEngine.serializeParameters(rawInputs));
                job.setProcessedQuerySql(processedQuery);
                job.setQuerySql(processedQuery);

                if (Boolean.TRUE.equals(request.getVerifyBeforeSave())) {
                    QueryVerificationRequest vReq = QueryVerificationRequest.builder()
                            .rawQuerySql(rawQuery)
                            .positionalParameters(request.getPositionalParameters())
                            .indexedParameters(request.getIndexedParameters())
                            .datasourceMode(job.getDatasourceMode())
                            .targetSchema(job.getTargetSchema())
                            .targetDataSourceId(request.getTargetDataSourceId())
                            .build();

                    QueryVerificationResponse vResp = queryEngine.verifyQuery(vReq);
                    job.setIsVerified(vResp.isValid());
                    job.setVerificationDetails(vResp.getMessage());

                    if (Boolean.TRUE.equals(request.getStrictVerification()) && !vResp.isValid()) {
                        throw new BatchServiceException("Strict Query Verification Failed: " + vResp.getMessage());
                    }
                }
            }

            if (request.getTargetDataSourceId() != null) {
                DataSourceRegistry ds = dsRepo.findById(request.getTargetDataSourceId())
                        .orElseThrow(() -> new ResourceNotFoundException("DataSourceRegistry not found: " + request.getTargetDataSourceId()));
                job.setTargetDataSource(ds);
            } else {
                job.setTargetDataSource(null);
            }

            // Clear BEAN_JOB fields when job is QUERY_JOB
            job.setExecutionMode(null);
            job.setTargetService(null);
            job.setBeanName(null);
            job.setMethodName(null);
            job.setTargetEndpoint(null);
        } else {
            ExecutionMode mode = request.getExecutionMode() != null ? request.getExecutionMode() : ExecutionMode.REMOTE_HTTP;
            job.setExecutionMode(mode);
            if (mode == ExecutionMode.INTERNAL) {
                job.setTargetService(null);
                job.setTargetEndpoint(null);
                job.setBeanName(trimOrNull(request.getBeanName()));
                job.setMethodName(trimOrNull(request.getMethodName()));
            } else {
                job.setTargetService(trimOrNull(request.getTargetService()));
                job.setBeanName(trimOrNull(request.getBeanName()));
                job.setMethodName(trimOrNull(request.getMethodName()));
                job.setTargetEndpoint(trimOrNull(request.getTargetEndpoint()));
                job.setHttpMethod(request.getHttpMethod() != null && !request.getHttpMethod().isBlank() ? request.getHttpMethod().trim().toUpperCase(Locale.ROOT) : "POST");
            }
            job.setTargetDataSource(null);
        }

        if (request.getRetryLimit() != null) {
            job.setRetryLimit(request.getRetryLimit());
        }
        if (request.getTimeoutSeconds() != null) {
            job.setTimeoutSeconds(request.getTimeoutSeconds());
        }
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            job.setStatus(request.getStatus().trim().toUpperCase(Locale.ROOT));
        }
        job.setDescription(request.getDescription());

        // Replace default parameters if supplied
        if (request.getDefaultParameters() != null) {
            if (job.getParameters() == null) {
                job.setParameters(new ArrayList<>());
            }
            job.getParameters().clear();
            jobRepo.flush();
            for (Map.Entry<String, Object> entry : request.getDefaultParameters().entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank()) {
                    continue;
                }
                job.addParameter(JobParameter.builder()
                        .paramKey(entry.getKey().trim())
                        .paramValue(entry.getValue() != null ? String.valueOf(entry.getValue()) : "")
                        .paramType("STRING")
                        .build());
            }
        }

        // Update schedule if supplied
        if (request.getSchedule() != null && request.getSchedule().getCronExpression() != null
                && !request.getSchedule().getCronExpression().isBlank()) {
            JobScheduleRequest sReq = request.getSchedule();
            JobSchedule schedule = job.getSchedule();
            if (schedule == null) {
                schedule = JobSchedule.builder()
                        .cronExpression(sReq.getCronExpression().trim())
                        .timeZone(sReq.getTimeZone() != null && !sReq.getTimeZone().isBlank() ? sReq.getTimeZone().trim() : "Asia/Kolkata")
                        .isEnabled(sReq.getIsEnabled() != null ? sReq.getIsEnabled() : false)
                        .startDate(sReq.getStartDate())
                        .endDate(sReq.getEndDate())
                        .build();
                job.setSchedule(schedule);
            } else {
                schedule.setCronExpression(sReq.getCronExpression().trim());
                if (sReq.getTimeZone() != null && !sReq.getTimeZone().isBlank()) {
                    schedule.setTimeZone(sReq.getTimeZone().trim());
                }
                if (sReq.getIsEnabled() != null) {
                    schedule.setIsEnabled(sReq.getIsEnabled());
                }
                schedule.setStartDate(sReq.getStartDate());
                schedule.setEndDate(sReq.getEndDate());
            }
        }

        entityManager.lock(job, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        job = jobRepo.saveAndFlush(job);

        // Keep runtime DynamicSchedulerService in sync with saved job status & schedule
        if (job.getSchedule() != null) {
            if ("ACTIVE".equalsIgnoreCase(job.getStatus()) && Boolean.TRUE.equals(job.getSchedule().getIsEnabled())) {
                schedulerService.scheduleJob(job.getSchedule());
            } else {
                schedulerService.cancelSchedule(job.getSchedule().getId());
            }
        }

        JobExecutionRecord lastRun = jobExecRepo.findFirstByJobDefinitionIdOrderByCreatedAtDesc(id).orElse(null);
        return mapToResponse(job, runningOpt.orElse(null), lastRun);
    }

    public JobSummaryResponse getSummary() {
        var fTotal = CompletableFuture.supplyAsync(jobRepo::count, dbReadExecutor);
        var fQueryJobs = CompletableFuture.supplyAsync(() -> jobRepo.countByJobType(JobType.QUERY_JOB), dbReadExecutor);
        var fBeanJobs = CompletableFuture.supplyAsync(() -> jobRepo.countByJobType(JobType.BEAN_JOB), dbReadExecutor);
        var fEnabledSchedules = CompletableFuture.supplyAsync(scheduleRepo::countActiveEnabledSchedules, dbReadExecutor);
        var fActiveJobs = CompletableFuture.supplyAsync(() -> jobRepo.countByStatus("ACTIVE"), dbReadExecutor);

        CompletableFuture.allOf(fTotal, fQueryJobs, fBeanJobs, fEnabledSchedules, fActiveJobs).join();

        return new JobSummaryResponse(
                fTotal.join(),
                fQueryJobs.join(),
                fBeanJobs.join(),
                fEnabledSchedules.join(),
                fActiveJobs.join()
        );
    }

    @Transactional(readOnly = true)
    public Page<JobDefinitionResponse> listJobs(String search,
                                                JobType jobType,
                                                String status,
                                                String targetService,
                                                Boolean scheduleEnabled,
                                                String sortBy,
                                                String sortDir,
                                                Pageable pageable) {
        int safePage = pageable != null ? Math.max(0, pageable.getPageNumber()) : 0;
        int requestedSize = pageable != null ? pageable.getPageSize() : 10;
        int safeSize = Math.min(Math.max(requestedSize, 1), 100);

        String resolvedSortBy = (sortBy != null && !sortBy.isBlank()) ? sortBy.trim() : "jobCode";
        String resolvedSortDir = (sortDir != null && !sortDir.isBlank()) ? sortDir.trim() : "asc";
        if (pageable != null && pageable.getSort().isSorted()) {
            var firstOrder = pageable.getSort().iterator().next();
            resolvedSortBy = firstOrder.getProperty();
            resolvedSortDir = firstOrder.isAscending() ? "asc" : "desc";
        }

        final String finalSortBy = resolvedSortBy;
        final boolean asc = !"desc".equalsIgnoreCase(resolvedSortDir);
        final String cleanSearch = (search != null && !search.trim().isEmpty()) ? search.trim().toLowerCase(Locale.ROOT) : null;
        final String cleanStatus = (status != null && !status.trim().isEmpty()) ? status.trim().toUpperCase(Locale.ROOT) : null;
        final String cleanTarget = (targetService != null && !targetService.trim().isEmpty()) ? targetService.trim() : null;

        Specification<JobDefinition> spec = (root, query, cb) -> {
            Join<JobDefinition, JobSchedule> scheduleJoin = root.join("schedule", JoinType.LEFT);
            List<Predicate> predicates = new ArrayList<>();

            if (cleanSearch != null) {
                String pattern = "%" + cleanSearch + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("jobCode"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("jobName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("targetService"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("beanName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("targetSchema"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("targetEndpoint"), "")), pattern)
                ));
            }

            if (jobType != null) {
                predicates.add(cb.equal(root.get("jobType"), jobType));
            }

            if (cleanStatus != null) {
                predicates.add(cb.equal(cb.upper(root.get("status")), cleanStatus));
            }

            if (cleanTarget != null) {
                if ("INTERNAL".equalsIgnoreCase(cleanTarget)) {
                    predicates.add(cb.equal(root.get("executionMode"), ExecutionMode.INTERNAL));
                } else if ("CUSTOM_WEBHOOK".equalsIgnoreCase(cleanTarget)) {
                    predicates.add(cb.and(
                            cb.equal(root.get("executionMode"), ExecutionMode.REMOTE_HTTP),
                            cb.isNull(root.get("targetService"))
                    ));
                } else {
                    predicates.add(cb.equal(root.get("targetService"), cleanTarget));
                }
            }

            if (Boolean.TRUE.equals(scheduleEnabled)) {
                predicates.add(cb.isTrue(scheduleJoin.get("isEnabled")));
            } else if (Boolean.FALSE.equals(scheduleEnabled)) {
                predicates.add(cb.or(
                        cb.isNull(scheduleJoin.get("id")),
                        cb.isFalse(scheduleJoin.get("isEnabled"))
                ));
            }

            boolean isCountQuery = query == null
                    || Long.class.equals(query.getResultType())
                    || long.class.equals(query.getResultType());
            if (!isCountQuery) {
                List<Order> orders = new ArrayList<>();
                switch (finalSortBy.toLowerCase(Locale.ROOT)) {
                    case "jobname" -> orders.add(asc ? cb.asc(cb.lower(root.get("jobName"))) : cb.desc(cb.lower(root.get("jobName"))));
                    case "jobtype", "type" -> orders.add(asc ? cb.asc(root.get("jobType")) : cb.desc(root.get("jobType")));
                    case "target", "targetservice" -> {
                        Expression<String> targetExpr = cb.lower(cb.coalesce(
                                root.get("targetService"),
                                cb.coalesce(root.get("targetSchema"),
                                        cb.coalesce(root.get("beanName"),
                                                cb.coalesce(root.get("targetEndpoint"), "")))
                        ));
                        orders.add(asc ? cb.asc(targetExpr) : cb.desc(targetExpr));
                        orders.add(asc ? cb.asc(cb.lower(cb.coalesce(root.get("beanName"), ""))) : cb.desc(cb.lower(cb.coalesce(root.get("beanName"), ""))));
                    }
                    case "beanname" -> orders.add(asc ? cb.asc(cb.lower(cb.coalesce(root.get("beanName"), ""))) : cb.desc(cb.lower(cb.coalesce(root.get("beanName"), ""))));
                    case "isverified", "verification" -> orders.add(asc ? cb.asc(cb.coalesce(root.get("isVerified"), false)) : cb.desc(cb.coalesce(root.get("isVerified"), false)));
                    case "schedule", "scheduleenabled" -> {
                        Expression<Boolean> enabledExpr = cb.coalesce(scheduleJoin.get("isEnabled"), false);
                        Expression<String> cronExpr = cb.coalesce(scheduleJoin.get("cronExpression"), "zzzzzz");
                        orders.add(asc ? cb.asc(enabledExpr) : cb.desc(enabledExpr));
                        orders.add(asc ? cb.asc(cronExpr) : cb.desc(cronExpr));
                    }
                    case "cron", "cronexpression" -> {
                        Expression<String> cronExpr = cb.coalesce(scheduleJoin.get("cronExpression"), "zzzzzz");
                        orders.add(asc ? cb.asc(cronExpr) : cb.desc(cronExpr));
                    }
                    case "status" -> orders.add(asc ? cb.asc(root.get("status")) : cb.desc(root.get("status")));
                    case "createdat" -> orders.add(asc ? cb.asc(root.get("createdAt")) : cb.desc(root.get("createdAt")));
                    case "id" -> orders.add(asc ? cb.asc(root.get("id")) : cb.desc(root.get("id")));
                    default -> orders.add(asc ? cb.asc(cb.lower(root.get("jobCode"))) : cb.desc(cb.lower(root.get("jobCode"))));
                }
                orders.add(cb.asc(root.get("id")));
                query.orderBy(orders);
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<JobDefinition> page = jobRepo.findAll(spec, PageRequest.of(safePage, safeSize));
        List<Long> jobIds = page.getContent().stream().map(JobDefinition::getId).toList();
        Map<Long, JobExecutionRecord> runningByJobId = jobIds.isEmpty()
                ? Map.of()
                : jobExecRepo.findByJobDefinitionIdInAndStatus(jobIds, ExecutionStatus.RUNNING).stream()
                        .collect(Collectors.toMap(r -> r.getJobDefinition().getId(), r -> r, (a, b) -> a));

        return page.map(job -> mapToResponse(job, runningByJobId.get(job.getId()), null));
    }

    @Transactional(readOnly = true)
    public JobDefinitionResponse getJob(Long id) {
        JobDefinition job = jobRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("JobDefinition not found with ID: " + id));
        var fActiveRun = CompletableFuture.supplyAsync(
                () -> jobExecRepo.findFirstByJobDefinitionIdAndStatusOrderByCreatedAtDesc(id, ExecutionStatus.RUNNING).orElse(null),
                dbReadExecutor);
        var fLastRun = CompletableFuture.supplyAsync(
                () -> jobExecRepo.findFirstByJobDefinitionIdOrderByCreatedAtDesc(id).orElse(null),
                dbReadExecutor);
        CompletableFuture.allOf(fActiveRun, fLastRun).join();
        return mapToResponse(job, fActiveRun.join(), fLastRun.join());
    }

    @Transactional
    public void deleteJob(Long id) {
        JobDefinition job = jobRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("JobDefinition not found with ID: " + id));
        Optional<JobExecutionRecord> runningOpt = jobExecRepo
                .findFirstByJobDefinitionIdAndStatusOrderByCreatedAtDesc(id, ExecutionStatus.RUNNING);
        if (runningOpt.isPresent()) {
            throw new JobConflictException("Cannot delete job [" + job.getJobCode() + "] while execution ["
                    + runningOpt.get().getExecutionId() + "] is RUNNING.");
        }
        if (job.getSchedule() != null) {
            schedulerService.cancelSchedule(job.getSchedule().getId());
        }
        jobRepo.delete(job);
        log.info("Deleted JobDefinition [{}]", job.getJobCode());
    }

    public JobDefinitionResponse mapToResponse(JobDefinition job) {
        return mapToResponse(job, null, null);
    }

    public JobDefinitionResponse mapToResponse(JobDefinition job, JobExecutionRecord activeRun, JobExecutionRecord lastRun) {
        Map<String, String> params = new HashMap<>();
        if (job.getParameters() != null) {
            for (JobParameter p : job.getParameters()) {
                params.put(p.getParamKey(), p.getParamValue());
            }
        }

        JobScheduleResponse scheduleResp = null;
        if (job.getSchedule() != null) {
            JobSchedule s = job.getSchedule();
            scheduleResp = JobScheduleResponse.builder()
                    .id(s.getId())
                    .jobDefinitionId(job.getId())
                    .cronExpression(s.getCronExpression())
                    .timeZone(s.getTimeZone())
                    .isEnabled(s.getIsEnabled())
                    .startDate(s.getStartDate())
                    .endDate(s.getEndDate())
                    .lastRunAt(s.getLastRunAt())
                    .nextRunAt(s.getNextRunAt())
                    .build();
        }

        JobDefinitionResponse resp = JobDefinitionResponse.builder()
                .id(job.getId())
                .jobCode(job.getJobCode())
                .jobName(job.getJobName())
                .jobType(job.getJobType())
                .datasourceMode(job.getDatasourceMode())
                .targetSchema(job.getTargetSchema())
                .targetDataSourceId(job.getTargetDataSource() != null ? job.getTargetDataSource().getId() : null)
                .targetDataSourceCode(job.getTargetDataSource() != null ? job.getTargetDataSource().getDsCode() : null)
                .rawQuerySql(job.getRawQuerySql())
                .queryParametersInput(job.getQueryParametersInput())
                .processedQuerySql(job.getProcessedQuerySql())
                .isVerified(job.getIsVerified())
                .verificationDetails(job.getVerificationDetails())
                .queryType(job.getQueryType())
                .targetWriteTable(job.getTargetWriteTable())
                .chunkSize(job.getChunkSize())
                .executionMode(job.getExecutionMode())
                .targetService(job.getTargetService())
                .beanName(job.getBeanName())
                .methodName(job.getMethodName())
                .targetEndpoint(job.getTargetEndpoint())
                .httpMethod(job.getHttpMethod())
                .retryLimit(job.getRetryLimit())
                .timeoutSeconds(job.getTimeoutSeconds())
                .status(job.getStatus())
                .description(job.getDescription())
                .defaultParameters(params)
                .schedule(scheduleResp)
                .createdAt(job.getCreatedAt())
                .updatedAt(job.getUpdatedAt())
                .build();

        resp.setVersion(job.getVersion());
        resp.setCurrentlyRunning(activeRun != null);
        if (activeRun != null) {
            resp.setActiveExecutionId(activeRun.getExecutionId());
            resp.setActiveExecutionStartedAt(activeRun.getStartTime());
        }
        if (lastRun != null) {
            resp.setLastExecutionStatus(lastRun.getStatus() != null ? lastRun.getStatus().name() : null);
            resp.setLastExecutedAt(lastRun.getStartTime());
        }
        return resp;
    }

    private boolean hasStructuralChanges(JobDefinition existing, JobDefinitionRequest req) {
        if (!Objects.equals(existing.getJobType(), req.getJobType())) {
            return true;
        }
        String reqStatus = req.getStatus() != null && !req.getStatus().isBlank()
                ? req.getStatus().trim().toUpperCase(Locale.ROOT)
                : existing.getStatus();
        if ("ACTIVE".equalsIgnoreCase(existing.getStatus()) && !"ACTIVE".equalsIgnoreCase(reqStatus)) {
            return true;
        }

        if (existing.getJobType() == JobType.BEAN_JOB) {
            ExecutionMode reqMode = req.getExecutionMode() != null ? req.getExecutionMode() : ExecutionMode.REMOTE_HTTP;
            if (!Objects.equals(existing.getExecutionMode(), reqMode)) {
                return true;
            }
            if (!Objects.equals(trimOrNull(existing.getTargetService()), trimOrNull(req.getTargetService()))) {
                return true;
            }
            if (!Objects.equals(trimOrNull(existing.getBeanName()), trimOrNull(req.getBeanName()))) {
                return true;
            }
            if (!Objects.equals(trimOrNull(existing.getMethodName()), trimOrNull(req.getMethodName()))) {
                return true;
            }
            if (trimOrNull(req.getTargetService()) == null
                    && reqMode == ExecutionMode.REMOTE_HTTP
                    && !Objects.equals(trimOrNull(existing.getTargetEndpoint()), trimOrNull(req.getTargetEndpoint()))) {
                return true;
            }
            return false;
        }

        // QUERY_JOB structural comparison
        DataSourceMode reqDsMode = req.getDatasourceMode() != null ? req.getDatasourceMode() : DataSourceMode.PRIMARY_DB;
        if (!Objects.equals(existing.getDatasourceMode(), reqDsMode)) {
            return true;
        }
        if (!Objects.equals(trimOrNull(existing.getTargetSchema()), trimOrNull(req.getTargetSchema()))) {
            return true;
        }
        Long existingDsId = existing.getTargetDataSource() != null ? existing.getTargetDataSource().getId() : null;
        if (!Objects.equals(existingDsId, req.getTargetDataSourceId())) {
            return true;
        }
        String reqSql = req.getRawQuerySql() != null ? req.getRawQuerySql() : req.getQuerySql();
        if (reqSql != null && !Objects.equals(trimOrNull(existing.getRawQuerySql()), trimOrNull(reqSql))) {
            return true;
        }
        return false;
    }

    private String trimOrNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void resolveAndValidateBeanJobTarget(JobDefinitionRequest request) {
        if (request.getJobType() != JobType.BEAN_JOB) {
            return;
        }
        ExecutionMode mode = request.getExecutionMode() != null ? request.getExecutionMode() : ExecutionMode.REMOTE_HTTP;
        if (mode == ExecutionMode.INTERNAL) {
            if (request.getBeanName() == null || request.getBeanName().isBlank()) {
                throw new BatchServiceException("beanName is required for INTERNAL BEAN_JOB");
            }
            return;
        }

        if (request.getTargetService() != null && !request.getTargetService().isBlank()) {
            MicroserviceTarget target = microserviceRegistry.findByServiceId(request.getTargetService())
                    .orElseThrow(() -> new BatchServiceException("Unknown target microservice: " + request.getTargetService()));
            if (request.getBeanName() == null || request.getBeanName().isBlank()) {
                throw new BatchServiceException("beanName is required when targeting microservice '" + target.getServiceId() + "'");
            }
            request.setTargetService(target.getServiceId());
            request.setTargetEndpoint(target.buildExecuteUrl());
            if (request.getHttpMethod() == null || request.getHttpMethod().isBlank()) {
                request.setHttpMethod("POST");
            }
        } else if (request.getTargetEndpoint() == null || request.getTargetEndpoint().isBlank()) {
            throw new BatchServiceException("Either targetService + beanName or targetEndpoint is required for REMOTE_HTTP BEAN_JOB");
        }
    }
}
