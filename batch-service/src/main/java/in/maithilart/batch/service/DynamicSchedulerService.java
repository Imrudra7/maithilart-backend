package in.maithilart.batch.service;

import in.maithilart.batch.constant.TriggerType;
import in.maithilart.batch.entity.JobSchedule;
import in.maithilart.batch.repository.JobScheduleRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Universal Dynamic Scheduler Engine.
 * Allows on-the-fly cron scheduling, cancellation, pause, and resumption without restarting the microservice.
 */
@Service
public class DynamicSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(DynamicSchedulerService.class);

    private final ThreadPoolTaskScheduler taskScheduler;
    private final JobScheduleRepository scheduleRepo;
    private final JobExecutionService executionService;

    // Track active scheduled futures by JobSchedule ID
    private final Map<Long, ScheduledFuture<?>> activeTasks = new ConcurrentHashMap<>();

    public DynamicSchedulerService(JobScheduleRepository scheduleRepo, JobExecutionService executionService) {
        this.scheduleRepo = scheduleRepo;
        this.executionService = executionService;

        this.taskScheduler = new ThreadPoolTaskScheduler();
        this.taskScheduler.setPoolSize(5);
        this.taskScheduler.setThreadNamePrefix("dynamic-batch-scheduler-");
        this.taskScheduler.initialize();
        log.info("Initialized DynamicSchedulerService ThreadPoolTaskScheduler.");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initAllActiveSchedules() {
        log.info("Loading and initializing all active job schedules from database...");
        List<JobSchedule> activeSchedules = scheduleRepo.findAllActiveSchedules();
        int scheduledCount = 0;
        for (JobSchedule schedule : activeSchedules) {
            try {
                scheduleJob(schedule);
                scheduledCount++;
            } catch (Exception e) {
                log.error("Failed to initialize schedule [id: {}, cron: {}]: {}",
                        schedule.getId(), schedule.getCronExpression(), e.getMessage());
            }
        }
        log.info("Successfully scheduled {} active batch jobs on startup.", scheduledCount);
    }

    public synchronized void scheduleJob(JobSchedule schedule) {
        cancelSchedule(schedule.getId());

        if (Boolean.FALSE.equals(schedule.getIsEnabled())) {
            log.info("Schedule [id: {}] is disabled. Skipping task registration.", schedule.getId());
            return;
        }

        String cron = schedule.getCronExpression();
        String zoneStr = schedule.getTimeZone() != null ? schedule.getTimeZone() : "UTC";
        TimeZone timeZone = TimeZone.getTimeZone(zoneStr);

        CronTrigger trigger = new CronTrigger(cron, timeZone);
        Long scheduleId = schedule.getId();
        Long jobDefId = schedule.getJobDefinition().getId();
        String jobCode = schedule.getJobDefinition().getJobCode();

        Runnable task = () -> {
            log.info("Cron trigger fired for Scheduled Job [{}] (Schedule ID: {})", jobCode, scheduleId);
            try {
                scheduleRepo.findById(scheduleId).ifPresent(s -> {
                    s.setLastRunAt(LocalDateTime.now());
                    scheduleRepo.save(s);
                });
                executionService.executeJob(jobDefId, null, TriggerType.SCHEDULED, "CRON_SCHEDULER");
            } catch (Exception e) {
                log.error("Scheduled execution failed for Job [{}]: {}", jobCode, e.getMessage(), e);
            }
        };

        ScheduledFuture<?> future = taskScheduler.schedule(task, trigger);
        activeTasks.put(scheduleId, future);
        log.info("Registered dynamic cron trigger [{}] for Job [{}] with timezone [{}]", cron, jobCode, zoneStr);
    }

    public synchronized void cancelSchedule(Long scheduleId) {
        ScheduledFuture<?> future = activeTasks.remove(scheduleId);
        if (future != null) {
            future.cancel(false);
            log.info("Cancelled dynamic schedule for scheduleId [{}]", scheduleId);
        }
    }

    @Transactional
    public synchronized void pauseSchedule(Long scheduleId) {
        scheduleRepo.findById(scheduleId).ifPresent(s -> {
            s.setIsEnabled(false);
            scheduleRepo.save(s);
            cancelSchedule(scheduleId);
            log.info("Paused schedule ID [{}]", scheduleId);
        });
    }

    @Transactional
    public synchronized void resumeSchedule(Long scheduleId) {
        scheduleRepo.findById(scheduleId).ifPresent(s -> {
            s.setIsEnabled(true);
            scheduleRepo.save(s);
            scheduleJob(s);
            log.info("Resumed schedule ID [{}]", scheduleId);
        });
    }

    @Transactional
    public synchronized int pauseAllSchedules() {
        List<JobSchedule> enabledSchedules = scheduleRepo.findByIsEnabledTrue();
        for (JobSchedule schedule : enabledSchedules) {
            schedule.setIsEnabled(false);
        }
        if (!enabledSchedules.isEmpty()) {
            scheduleRepo.saveAll(enabledSchedules);
        }

        int cancelledFutures = 0;
        for (Map.Entry<Long, ScheduledFuture<?>> entry : activeTasks.entrySet()) {
            ScheduledFuture<?> future = entry.getValue();
            if (future != null) {
                future.cancel(false);
                cancelledFutures++;
            }
        }
        activeTasks.clear();

        log.info("Paused all schedules: dbUpdated={}, activeTimersCancelled={}", enabledSchedules.size(), cancelledFutures);
        return enabledSchedules.size();
    }

    @Transactional
    public synchronized int resumeAllSchedules() {
        List<JobSchedule> disabledSchedules = scheduleRepo.findAll().stream()
                .filter(s -> !Boolean.TRUE.equals(s.getIsEnabled()))
                .filter(s -> s.getCronExpression() != null && !s.getCronExpression().isBlank())
                .toList();

        if (disabledSchedules.isEmpty()) {
            return 0;
        }

        for (JobSchedule schedule : disabledSchedules) {
            schedule.setIsEnabled(true);
        }
        scheduleRepo.saveAll(disabledSchedules);

        int scheduledCount = 0;
        for (JobSchedule schedule : disabledSchedules) {
            scheduleJob(schedule);
            scheduledCount++;
        }

        log.info("Resumed all disabled schedules: enabledCount={}", scheduledCount);
        return scheduledCount;
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down DynamicSchedulerService and cancelling all scheduled tasks...");
        activeTasks.values().forEach(f -> f.cancel(true));
        activeTasks.clear();
        taskScheduler.shutdown();
    }
}
