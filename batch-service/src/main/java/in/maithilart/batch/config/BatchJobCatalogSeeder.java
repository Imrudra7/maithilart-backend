package in.maithilart.batch.config;

import in.maithilart.batch.config.MicroserviceRegistryProperties.MicroserviceTarget;
import in.maithilart.batch.constant.ExecutionMode;
import in.maithilart.batch.constant.JobType;
import in.maithilart.batch.entity.JobDefinition;
import in.maithilart.batch.entity.JobParameter;
import in.maithilart.batch.entity.JobSchedule;
import in.maithilart.batch.repository.JobDefinitionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Idempotently seeds all standard MaithilArt e-commerce BEAN_JOB definitions
 * and their standard cron schedules on startup.
 *
 * All seeded schedules are created with isEnabled=false (OFF) so nothing executes
 * automatically until explicitly enabled from the Batch Dashboard or executed manually.
 */
@Component
public class BatchJobCatalogSeeder {

    private static final Logger log = LoggerFactory.getLogger(BatchJobCatalogSeeder.class);
    private static final String DEFAULT_TIME_ZONE = "Asia/Kolkata";

    private final JobDefinitionRepository jobRepository;
    private final MicroserviceRegistryProperties microserviceRegistry;

    public BatchJobCatalogSeeder(JobDefinitionRepository jobRepository,
                                 MicroserviceRegistryProperties microserviceRegistry) {
        this.jobRepository = jobRepository;
        this.microserviceRegistry = microserviceRegistry;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedStandardCatalog() {
        List<JobSeedSpec> catalog = buildCatalog();
        int created = 0;
        int skipped = 0;

        for (JobSeedSpec spec : catalog) {
            if (jobRepository.existsByJobCode(spec.jobCode())) {
                skipped++;
                continue;
            }

            String endpoint = null;
            if (spec.executionMode() == ExecutionMode.REMOTE_HTTP && spec.targetService() != null) {
                endpoint = microserviceRegistry.findByServiceId(spec.targetService())
                        .map(MicroserviceTarget::buildExecuteUrl)
                        .orElse(null);
            }

            JobDefinition job = JobDefinition.builder()
                    .jobCode(spec.jobCode())
                    .jobName(spec.jobName())
                    .jobType(JobType.BEAN_JOB)
                    .executionMode(spec.executionMode())
                    .targetService(spec.targetService())
                    .beanName(spec.beanName())
                    .targetEndpoint(endpoint)
                    .httpMethod(spec.executionMode() == ExecutionMode.REMOTE_HTTP ? "POST" : null)
                    .status("ACTIVE")
                    .description(spec.description())
                    .build();

            for (ParamSpec p : spec.parameters()) {
                JobParameter param = JobParameter.builder()
                        .jobDefinition(job)
                        .paramKey(p.key())
                        .paramValue(p.value())
                        .paramType(p.type())
                        .isRequired(false)
                        .description(p.description())
                        .build();
                job.addParameter(param);
            }

            JobSchedule schedule = JobSchedule.builder()
                    .jobDefinition(job)
                    .cronExpression(spec.cronExpression())
                    .timeZone(DEFAULT_TIME_ZONE)
                    .isEnabled(false) // Strictly OFF by default
                    .build();
            job.setSchedule(schedule);

            jobRepository.save(job);
            created++;
        }

        log.info("BatchJobCatalogSeeder complete: created={}, alreadyExisting={}, totalCatalog={}. All seeded schedules are OFF (isEnabled=false).",
                created, skipped, catalog.size());
    }

    private List<JobSeedSpec> buildCatalog() {
        return List.of(
                // ================= ORDER SERVICE =================
                remote("ORD_CANCEL_UNPAID_PENDING",
                        "Order: Cancel Unpaid Pending Orders",
                        "order-service",
                        "cancelUnpaidPendingOrdersJob",
                        "0 */5 * * * *",
                        "Auto-cancels PENDING_PAYMENT orders older than timeoutMinutes, releases reserved stock via EventBus, and logs status history. Standard cadence: every 5 minutes.",
                        List.of(
                                param("timeoutMinutes", "10", "NUMBER", "Age in minutes before unpaid order is cancelled"),
                                param("dryRun", "false", "BOOLEAN", "Preview without cancelling when true")
                        )),
                remote("ORD_CANCEL_STUCK_PROCESSING",
                        "Order: Cancel Stuck Processing Orders",
                        "order-service",
                        "autoCancelStuckProcessingOrdersJob",
                        "0 */30 * * * *",
                        "Failsafe cleanup for CONFIRMED/PROCESSING orders stuck beyond staleHours without shipment progression. Standard cadence: every 30 minutes.",
                        List.of(
                                param("staleHours", "24", "NUMBER", "Hours after which stuck order is flagged/cancelled"),
                                param("dryRun", "true", "BOOLEAN", "Preview without modifying orders")
                        )),
                remote("ORD_AUTO_COMPLETE_DELIVERED",
                        "Order: Auto-Complete Delivered Orders",
                        "order-service",
                        "autoCompleteDeliveredOrdersJob",
                        "0 0 2 * * *",
                        "Closes DELIVERED orders once returnWindowDays has elapsed without dispute and records COMPLETED history. Standard cadence: daily 02:00 IST.",
                        List.of(
                                param("returnWindowDays", "7", "NUMBER", "Days after delivery before closing order"),
                                param("dryRun", "false", "BOOLEAN", "Preview without completing orders")
                        )),
                remote("ORD_DAILY_RECON_SUMMARY",
                        "Order: Daily GMV & Status Summary",
                        "order-service",
                        "dailyOrderReconciliationSummaryJob",
                        "0 30 23 * * *",
                        "Computes daily order volume, GMV, and status breakdown over lookbackHours for ops reconciliation. Standard cadence: daily 23:30 IST.",
                        List.of(
                                param("lookbackHours", "24", "NUMBER", "Lookback window in hours")
                        )),
                remote("ORD_DIAGNOSTIC_PING",
                        "Order: Diagnostic Smoke Ping",
                        "order-service",
                        "orderDiagnosticPingJob",
                        "0 0 */6 * * *",
                        "Read-only connectivity & order count health check for testing order-service bean execution. Standard cadence: every 6 hours.",
                        List.of(
                                param("note", "smoke-test", "STRING", "Optional diagnostic trace note")
                        )),

                // ================= PAYMENT SERVICE =================
                remote("PAY_RECONCILE_PENDING",
                        "Payment: Reconcile Pending Gateway Transactions",
                        "payment-service",
                        "reconcilePendingPaymentsJob",
                        "0 */10 * * * *",
                        "Finds PAYMENT_PENDING attempts older than olderThanMinutes to verify or reconcile against gateway state. Standard cadence: every 10 minutes.",
                        List.of(
                                param("olderThanMinutes", "10", "NUMBER", "Minimum age of pending payments to reconcile"),
                                param("dryRun", "true", "BOOLEAN", "Report pending transactions without modifying status")
                        )),
                remote("PAY_RETRY_FAILED_REFUNDS",
                        "Payment: Retry Failed Refunds",
                        "payment-service",
                        "retryFailedRefundsJob",
                        "0 */30 * * * *",
                        "Re-attempts FAILED or REFUND_PENDING refund records up to maxAttempts. Standard cadence: every 30 minutes.",
                        List.of(
                                param("maxAttempts", "3", "NUMBER", "Maximum refund retry count"),
                                param("dryRun", "false", "BOOLEAN", "Preview retryable refunds when true")
                        )),
                remote("PAY_EXPIRE_STALE_ATTEMPTS",
                        "Payment: Expire Stale Payment Attempts",
                        "payment-service",
                        "expireStalePaymentAttemptsJob",
                        "0 0 * * * *",
                        "Marks abandoned PAYMENT_PENDING sessions older than expiryMinutes as EXPIRED. Standard cadence: hourly.",
                        List.of(
                                param("expiryMinutes", "60", "NUMBER", "Minutes after which pending attempt expires"),
                                param("dryRun", "false", "BOOLEAN", "Preview without expiring attempts")
                        )),
                remote("PAY_PURGE_WEBHOOK_LOGS",
                        "Payment: Purge Old Processed Webhook Logs",
                        "payment-service",
                        "purgeOldWebhookLogsJob",
                        "0 0 3 * * SUN",
                        "Deletes already-processed Razorpay webhook audit logs older than retentionDays. Standard cadence: weekly Sunday 03:00 IST.",
                        List.of(
                                param("retentionDays", "90", "NUMBER", "Days to retain processed webhook logs"),
                                param("dryRun", "false", "BOOLEAN", "Count eligible rows without deleting")
                        )),
                remote("PAY_DIAGNOSTIC_PING",
                        "Payment: Diagnostic Smoke Ping",
                        "payment-service",
                        "paymentDiagnosticPingJob",
                        "0 0 */6 * * *",
                        "Read-only connectivity & payment/refund/webhook counts smoke check. Standard cadence: every 6 hours.",
                        List.of(
                                param("note", "smoke-test", "STRING", "Optional diagnostic trace note")
                        )),

                // ================= INVENTORY SERVICE =================
                remote("INV_RELEASE_EXPIRED_RESERVATIONS",
                        "Inventory: Release Expired Stock Reservations",
                        "inventory-service",
                        "releaseExpiredStockReservationsJob",
                        "0 */5 * * * *",
                        "Releases abandoned PENDING checkout stock reservations older than reservationTtlMinutes back to available stock. Standard cadence: every 5 minutes.",
                        List.of(
                                param("reservationTtlMinutes", "20", "NUMBER", "Reservation hold TTL in minutes"),
                                param("dryRun", "false", "BOOLEAN", "Preview expired reservations without releasing")
                        )),
                remote("INV_LOW_STOCK_ALERT",
                        "Inventory: Low Stock & Out-of-Stock Alert Audit",
                        "inventory-service",
                        "lowStockAlertJob",
                        "0 0 */2 * * *",
                        "Scans SKUs where availableQuantity <= threshold and generates restock alert summary. Standard cadence: every 2 hours.",
                        List.of(
                                param("threshold", "5", "NUMBER", "Low-stock alert unit threshold")
                        )),
                remote("INV_AUDIT_RECONCILIATION",
                        "Inventory: Negative/Over-Reserved Stock Audit",
                        "inventory-service",
                        "inventoryAuditReconciliationJob",
                        "0 30 1 * * *",
                        "Audits inventory rows for negative quantities or reserved > available anomalies. Standard cadence: daily 01:30 IST.",
                        List.of(
                                param("autoFix", "false", "BOOLEAN", "Automatically clamp anomalies if true")
                        )),
                remote("INV_ARCHIVE_OLD_MOVEMENTS",
                        "Inventory: Archive Old Stock Movement Ledger",
                        "inventory-service",
                        "archiveOldStockMovementsJob",
                        "0 30 3 1 * *",
                        "Purges/archives stock movement ledger entries older than retentionDays. Standard cadence: monthly 1st 03:30 IST.",
                        List.of(
                                param("retentionDays", "180", "NUMBER", "Retention window in days"),
                                param("dryRun", "true", "BOOLEAN", "Count eligible rows without deleting")
                        )),

                // ================= CART SERVICE =================
                remote("CART_MARK_ABANDONED",
                        "Cart: Mark Abandoned Checkout Carts",
                        "cart-service",
                        "markAbandonedCartsJob",
                        "0 0 * * * *",
                        "Transitions ACTIVE non-empty carts untouched for inactiveHours to ABANDONED for recovery campaigns. Standard cadence: hourly.",
                        List.of(
                                param("inactiveHours", "24", "NUMBER", "Hours of inactivity before marking abandoned"),
                                param("dryRun", "false", "BOOLEAN", "Preview without updating cart status")
                        )),
                remote("CART_EXPIRE_PURGE_OLD",
                        "Cart: Expire & Purge Stale Carts",
                        "cart-service",
                        "expireAndPurgeOldCartsJob",
                        "0 0 4 * * *",
                        "Expires ABANDONED carts older than expireDays and purges EXPIRED/CONVERTED carts older than purgeDays. Standard cadence: daily 04:00 IST.",
                        List.of(
                                param("expireDays", "30", "NUMBER", "Days before abandoned cart is marked EXPIRED"),
                                param("purgeDays", "90", "NUMBER", "Days before expired/converted cart is deleted"),
                                param("dryRun", "false", "BOOLEAN", "Preview without mutating carts")
                        )),
                remote("CART_SYNC_INACTIVE_PRODUCTS",
                        "Cart: Prune Deactivated Products From Active Carts",
                        "cart-service",
                        "syncCartWithInactiveProductsJob",
                        "0 15 */6 * * *",
                        "Validates items in ACTIVE carts against product-service and flags/removes deactivated products. Standard cadence: every 6 hours at :15.",
                        List.of(
                                param("dryRun", "true", "BOOLEAN", "Audit stale cart items without deleting")
                        )),

                // ================= PRODUCT SERVICE =================
                remote("PRD_DEACTIVATE_ZERO_STOCK",
                        "Product: Deactivate Zero-Stock Catalog Items",
                        "product-service",
                        "deactivateZeroStockProductsJob",
                        "0 0 */4 * * *",
                        "Cross-checks active product variants against inventory-service bulk stock and flags/deactivates zero-stock products. Standard cadence: every 4 hours.",
                        List.of(
                                param("dryRun", "true", "BOOLEAN", "Audit zero-stock products without deactivating"),
                                param("batchSize", "100", "NUMBER", "Variant batch size for inventory bulk lookup")
                        )),
                remote("PRD_CACHE_WARMUP_EVICT",
                        "Product: Redis Catalog Cache Warmup & Evict",
                        "product-service",
                        "catalogCacheWarmupAndEvictJob",
                        "0 0 5 * * *",
                        "Evicts stale merchant category caches and warms active product entries in Redis. Standard cadence: daily 05:00 IST.",
                        List.of(
                                param("evictCategories", "true", "BOOLEAN", "Evict flat/tree category caches"),
                                param("warmProducts", "true", "BOOLEAN", "Pre-populate active products into Redis"),
                                param("limit", "200", "NUMBER", "Maximum products to warm")
                        )),
                remote("PRD_MERCHANT_HEALTH_AUDIT",
                        "Product: Merchant Catalog Data Quality Audit",
                        "product-service",
                        "merchantCatalogHealthAuditJob",
                        "0 30 6 * * *",
                        "Detects products missing images/descriptions/variants, non-leaf categories, or invalid pricing. Standard cadence: daily 06:30 IST.",
                        List.of()),
                remote("PRD_DIAGNOSTIC_PING",
                        "Product: Diagnostic Smoke Ping",
                        "product-service",
                        "productDiagnosticPingJob",
                        "0 0 */6 * * *",
                        "Read-only connectivity & product/variant/category count check. Standard cadence: every 6 hours.",
                        List.of(
                                param("note", "smoke-test", "STRING", "Optional diagnostic trace note")
                        )),

                // ================= AUTH SERVICE =================
                remote("AUTH_PURGE_EXPIRED_TOKENS",
                        "Auth: Purge Expired & Revoked Refresh Tokens",
                        "auth-service",
                        "purgeExpiredRefreshTokensJob",
                        "0 0 2 * * *",
                        "Cleans expired or revoked JWT refresh tokens older than graceDays from auth.refresh_tokens. Standard cadence: daily 02:00 IST.",
                        List.of(
                                param("graceDays", "1", "NUMBER", "Grace days after expiration before purge"),
                                param("dryRun", "false", "BOOLEAN", "Count eligible tokens without deleting")
                        )),
                remote("AUTH_UNLOCK_TEMP_LOCKED",
                        "Auth: Unlock Temporarily Locked Accounts",
                        "auth-service",
                        "unlockTemporaryLockedAccountsJob",
                        "0 */15 * * * *",
                        "Automatically unlocks accounts locked for failed logins once lockDurationMinutes has elapsed. Standard cadence: every 15 minutes.",
                        List.of(
                                param("lockDurationMinutes", "30", "NUMBER", "Cooldown duration before auto-unlock"),
                                param("dryRun", "false", "BOOLEAN", "Preview accounts without unlocking")
                        )),
                remote("AUTH_SECURITY_ANOMALY_AUDIT",
                        "Auth: Daily Security Posture & Lockout Audit",
                        "auth-service",
                        "securityAnomalyAuditJob",
                        "0 0 7 * * *",
                        "Reports disabled accounts, locked accounts, elevated failed-login users, and stale passwords. Standard cadence: daily 07:00 IST.",
                        List.of(
                                param("failedAttemptThreshold", "3", "NUMBER", "Threshold for elevated failed logins"),
                                param("passwordMaxAgeDays", "180", "NUMBER", "Password rotation threshold in days")
                        )),

                // ================= USER SERVICE =================
                remote("USR_NORMALIZE_PROFILES",
                        "User: Normalize User Profile Fields",
                        "user-service",
                        "normalizeUserProfilesJob",
                        "0 15 3 * * *",
                        "Standardizes user profile emails (trim/lowercase), full names, and phone numbers. Standard cadence: daily 03:15 IST.",
                        List.of(
                                param("dryRun", "true", "BOOLEAN", "Preview profiles needing cleanup without writing")
                        )),
                remote("USR_INACTIVE_ENGAGEMENT_DIGEST",
                        "User: Weekly Inactive & Incomplete Profile Digest",
                        "user-service",
                        "inactiveUserEngagementDigestJob",
                        "0 0 9 * * MON",
                        "Measures incomplete profiles (missing phone/address) and dormant user accounts beyond inactiveDays. Standard cadence: weekly Monday 09:00 IST.",
                        List.of(
                                param("inactiveDays", "30", "NUMBER", "Inactivity threshold in days")
                        )),

                // ================= NOTIFICATION SERVICE =================
                remote("NTF_RECOVER_STUCK_IN_PROGRESS",
                        "Notification: Recover Stuck In-Progress Deliveries",
                        "notification-service",
                        "recoverStuckInProgressNotificationsJob",
                        "0 */5 * * * *",
                        "Resets notification deliveries stuck in IN_PROGRESS beyond staleMinutes back to PENDING. Standard cadence: every 5 minutes.",
                        List.of(
                                param("staleMinutes", "15", "NUMBER", "Minutes before IN_PROGRESS delivery is considered stuck"),
                                param("dryRun", "false", "BOOLEAN", "Preview without resetting deliveries")
                        )),
                remote("NTF_RETRY_DEAD_LETTERS",
                        "Notification: Replay Dead-Letter Deliveries",
                        "notification-service",
                        "retryDeadLetterNotificationsJob",
                        "0 */30 * * * *",
                        "Re-queues DEAD_LETTER notification deliveries back to PENDING with optional attempt reset. Standard cadence: every 30 minutes.",
                        List.of(
                                param("maxItems", "50", "NUMBER", "Maximum dead-letter items to requeue per run"),
                                param("resetAttempts", "true", "BOOLEAN", "Reset attemptCount to 0"),
                                param("dryRun", "true", "BOOLEAN", "Count eligible dead-letters without mutating")
                        )),
                remote("NTF_PURGE_OLD_LOGS",
                        "Notification: Purge Old Successful Delivery Logs",
                        "notification-service",
                        "purgeOldNotificationLogsJob",
                        "0 30 3 * * SUN",
                        "Deletes successful notification deliveries and orphan processed notifications older than retentionDays. Standard cadence: weekly Sunday 03:30 IST.",
                        List.of(
                                param("retentionDays", "60", "NUMBER", "Retention period in days")
                        )),

                // ================= EVENTBUS SERVICE =================
                remote("BUS_RECOVER_STUCK_DELIVERIES",
                        "EventBus: Recover Stuck In-Progress Event Deliveries",
                        "maithil-eventbus",
                        "recoverStuckEventDeliveriesJob",
                        "0 */5 * * * *",
                        "Resets communicator deliveries stuck in IN_PROGRESS beyond staleMinutes back to PENDING. Standard cadence: every 5 minutes.",
                        List.of(
                                param("staleMinutes", "10", "NUMBER", "Minutes before IN_PROGRESS event delivery is considered stuck"),
                                param("dryRun", "false", "BOOLEAN", "Preview without mutating deliveries")
                        )),
                remote("BUS_REPLAY_DEAD_LETTERS",
                        "EventBus: Replay Dead-Letter Event Deliveries",
                        "maithil-eventbus",
                        "replayDeadLetterEventsJob",
                        "0 */30 * * * *",
                        "Replays DEAD_LETTER eventbus deliveries back to PENDING with reset retry count. Standard cadence: every 30 minutes.",
                        List.of(
                                param("maxItems", "50", "NUMBER", "Maximum dead-letter deliveries to replay per run"),
                                param("resetAttempts", "true", "BOOLEAN", "Reset attemptCount to 0"),
                                param("dryRun", "true", "BOOLEAN", "Preview eligible dead-letters without mutating")
                        )),
                remote("BUS_PURGE_PROCESSED_EVENTS",
                        "EventBus: Purge Old Dispatched Events & Deliveries",
                        "maithil-eventbus",
                        "purgeProcessedEventsJob",
                        "0 0 4 * * SUN",
                        "Purges old SUCCESS event deliveries and completed parent events older than retentionDays. Standard cadence: weekly Sunday 04:00 IST.",
                        List.of(
                                param("retentionDays", "45", "NUMBER", "Retention window in days")
                        )),

                // ================= USER SERVICE (ACTIVITY CLEANUP) =================
                remote("USER_CLEANUP_ACTIVITY_EVENTS",
                        "User: Cleanup Old Activity Events",
                        "user-service",
                        "cleanupUserActivityEventsJob",
                        "0 30 3 * * *",
                        "Purges user_activity_events older than retentionDays (default 30) to keep Cloud SQL storage lean. Standard cadence: daily 03:30 IST.",
                        List.of(
                                param("retentionDays", "30", "NUMBER", "Retention window in days"),
                                param("dryRun", "false", "BOOLEAN", "Preview count without deleting")
                        )),

                // ================= BATCH SERVICE (INTERNAL TEST & QA) =================
                internal("BATCH_DIAGNOSTIC_TEST",
                        "Batch QA: Internal Diagnostic Smoke Test",
                        "batchDiagnosticTestJob",
                        "0 0 * * * *",
                        "Local MaithilBatchJob smoke test inside batch-service verifying parameter passing, duration metrics, and live status. Standard cadence: hourly (test).",
                        List.of(
                                param("delayMs", "500", "NUMBER", "Simulated work delay in milliseconds"),
                                param("itemCount", "25", "NUMBER", "Simulated write count reported to metrics"),
                                param("note", "smoke-test", "STRING", "Diagnostic message tag")
                        )),
                internal("BATCH_SIMULATED_FAILURE_TEST",
                        "Batch QA: Simulated Failure & Retry Test",
                        "simulatedFailureTestJob",
                        "0 0 0 1 1 *",
                        "Controlled QA test bean for verifying FAILED status handling, alerts, and manual retry flows. Standard cadence: manual QA only (Jan 1 placeholder).",
                        List.of(
                                param("shouldFail", "true", "BOOLEAN", "Set false to make test pass"),
                                param("throwException", "false", "BOOLEAN", "Throw IllegalStateException instead of returning fail result"),
                                param("reason", "QA simulated batch job failure", "STRING", "Failure reason shown in execution history")
                        ))
        );
    }

    private static JobSeedSpec remote(String jobCode, String jobName, String targetService,
                                      String beanName, String cron, String description,
                                      List<ParamSpec> params) {
        return new JobSeedSpec(jobCode, jobName, ExecutionMode.REMOTE_HTTP, targetService, beanName, cron, description, params);
    }

    private static JobSeedSpec internal(String jobCode, String jobName, String beanName,
                                        String cron, String description, List<ParamSpec> params) {
        return new JobSeedSpec(jobCode, jobName, ExecutionMode.INTERNAL, null, beanName, cron, description, params);
    }

    private static ParamSpec param(String key, String value, String type, String description) {
        return new ParamSpec(key, value, type, description);
    }

    private record JobSeedSpec(
            String jobCode,
            String jobName,
            ExecutionMode executionMode,
            String targetService,
            String beanName,
            String cronExpression,
            String description,
            List<ParamSpec> parameters
    ) {}

    private record ParamSpec(String key, String value, String type, String description) {}
}
