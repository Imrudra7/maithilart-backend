package in.maithilart.order.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.order.client.InventoryClient;
import in.maithilart.order.entity.Order;
import in.maithilart.order.entity.OrderStatusHistory;
import in.maithilart.order.repository.OrderRepository;
import in.maithilart.order.repository.OrderStatusHistoryRepository;
import in.maithilart.order.util.OrderEventBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component("autoCancelStuckProcessingOrdersJob")
public class AutoCancelStuckProcessingOrdersJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(AutoCancelStuckProcessingOrdersJob.class);

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository statusHistoryRepository;
    private final OrderEventBridge orderEventBridge;
    private final InventoryClient inventoryClient;

    public AutoCancelStuckProcessingOrdersJob(OrderRepository orderRepository,
                                              OrderStatusHistoryRepository statusHistoryRepository,
                                              OrderEventBridge orderEventBridge,
                                              InventoryClient inventoryClient) {
        this.orderRepository = orderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.orderEventBridge = orderEventBridge;
        this.inventoryClient = inventoryClient;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int slaHours = Math.max(1, BatchParamHelper.getIntAny(
                parameters, 72, "staleHours", "slaHours"));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", true);
        boolean autoCancel = (parameters != null && parameters.containsKey("autoCancel"))
                ? BatchParamHelper.getBoolean(parameters, "autoCancel", false)
                : !dryRun;
        boolean cancelPaidOrders = BatchParamHelper.getBoolean(parameters, "cancelPaidOrders", false);
        Instant cutoff = Instant.now().minus(slaHours, ChronoUnit.HOURS);

        String confirmed = String.valueOf(MaithilConstants.ORDER_CONFIRMED);
        String processing = String.valueOf(MaithilConstants.ORDER_PROCESSING);

        List<Order> stuckOrders = orderRepository.findAll().stream()
                .filter(o -> confirmed.equals(o.getStatus()) || processing.equals(o.getStatus()))
                .filter(o -> o.getUpdatedAt() != null && o.getUpdatedAt().isBefore(cutoff))
                .toList();

        List<String> cancelledIds = new ArrayList<>();
        List<String> flaggedPaidIds = new ArrayList<>();
        if (autoCancel) {
            for (Order candidate : stuckOrders) {
                Order locked = orderRepository.findLockedById(candidate.getId()).orElse(null);
                if (locked == null || (!confirmed.equals(locked.getStatus()) && !processing.equals(locked.getStatus()))) {
                    continue;
                }
                boolean isPaid = MaithilConstants.PAYMENT_SUCCESS.equalsIgnoreCase(locked.getPaymentStatus());
                if (isPaid && !cancelPaidOrders) {
                    flaggedPaidIds.add(locked.getId().toString());
                    continue;
                }
                locked.setStatus(MaithilConstants.ORDER_CANCELLED);
                orderRepository.save(locked);

                try {
                    inventoryClient.releaseOrder(locked.getId(), Collections.emptyList());
                } catch (Exception ex) {
                    log.warn("Inventory release skipped for stuck orderId={}: {}", locked.getId(), ex.getMessage());
                }

                String reasonPrefix = isPaid ? "MANUAL_REFUND_REQUIRED: " : "";
                OrderStatusHistory history = new OrderStatusHistory();
                history.setId(UUID.randomUUID());
                history.setOrderId(locked.getId());
                history.setStatus(MaithilConstants.ORDER_CANCELLED);
                history.setRemarks(reasonPrefix + "Auto-cancelled stuck processing order exceeding " + slaHours + "h SLA");
                history.setChangedBy("BATCH_SYSTEM");
                statusHistoryRepository.save(history);

                orderEventBridge.publishOrderCancelled(locked,
                        reasonPrefix + "Auto-cancelled stuck processing order exceeding " + slaHours + "h SLA");
                cancelledIds.add(locked.getId().toString());
            }
        }

        String action = autoCancel ? "Cancelled" : "Flagged (SLA alert)";
        int processedCount = autoCancel ? cancelledIds.size() : stuckOrders.size();
        return BatchJobExecutionResult.ok(
                action + " " + processedCount + " stuck orders exceeding " + slaHours + "h SLA"
                        + (flaggedPaidIds.isEmpty() ? "" : " (skipped " + flaggedPaidIds.size() + " paid orders requiring refund review)"),
                processedCount,
                Map.of(
                        "staleHours", slaHours,
                        "slaHours", slaHours,
                        "dryRun", !autoCancel,
                        "autoCancel", autoCancel,
                        "stuckOrderIds", stuckOrders.stream().map(o -> o.getId().toString()).toList(),
                        "cancelledOrderIds", cancelledIds,
                        "skippedPaidOrderIds", flaggedPaidIds
                )
        );
    }

    @Override
    public String getDescription() {
        return "Detects or safely cancels stuck confirmed/processing orders beyond staleHours/slaHours (default 72h; skips paid orders unless cancelPaidOrders=true)";
    }
}
