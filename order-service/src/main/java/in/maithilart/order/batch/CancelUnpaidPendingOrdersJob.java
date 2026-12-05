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

@Component("cancelUnpaidPendingOrdersJob")
public class CancelUnpaidPendingOrdersJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(CancelUnpaidPendingOrdersJob.class);

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository statusHistoryRepository;
    private final OrderEventBridge orderEventBridge;
    private final InventoryClient inventoryClient;

    public CancelUnpaidPendingOrdersJob(OrderRepository orderRepository,
                                        OrderStatusHistoryRepository statusHistoryRepository,
                                        OrderEventBridge orderEventBridge,
                                        InventoryClient inventoryClient) {
        this.orderRepository = orderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.orderEventBridge = orderEventBridge;
        this.inventoryClient = inventoryClient;
    }

    private boolean isUnpaidPendingOrder(Order o) {
        if (o == null) {
            return false;
        }
        boolean unpaid = MaithilConstants.PAYMENT_PENDING.equalsIgnoreCase(o.getPaymentStatus())
                || MaithilConstants.PAYMENT_FAILED.equalsIgnoreCase(o.getPaymentStatus())
                || MaithilConstants.ORDER_PAYMENT_FAILED.equalsIgnoreCase(o.getPaymentStatus());
        boolean pendingState = MaithilConstants.ORDER_CREATED.equals(o.getStatus())
                || MaithilConstants.ORDER_PAYMENT_PENDING.equals(o.getStatus());
        return unpaid && pendingState;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int cutoffMinutes = Math.max(1, BatchParamHelper.getIntAny(
                parameters, 30, "timeoutMinutes", "cutoffMinutes"));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(cutoffMinutes, ChronoUnit.MINUTES);

        List<Order> candidates = orderRepository.findAll().stream()
                .filter(this::isUnpaidPendingOrder)
                .filter(o -> o.getCreatedAt() != null && o.getCreatedAt().isBefore(cutoff))
                .toList();

        List<String> cancelledIds = new ArrayList<>();
        if (dryRun) {
            for (Order order : candidates) {
                cancelledIds.add(order.getId().toString());
            }
        } else {
            for (Order candidate : candidates) {
                Order locked = orderRepository.findLockedById(candidate.getId()).orElse(null);
                if (!isUnpaidPendingOrder(locked)) {
                    continue;
                }
                locked.setStatus(MaithilConstants.ORDER_CANCELLED);
                locked.setPaymentStatus(MaithilConstants.ORDER_PAYMENT_FAILED);
                orderRepository.save(locked);

                try {
                    inventoryClient.releaseOrder(locked.getId(), Collections.emptyList());
                } catch (Exception ex) {
                    log.warn("Synchronous inventory release skipped for batch-cancelled orderId={}: {}",
                            locked.getId(), ex.getMessage());
                }

                OrderStatusHistory history = new OrderStatusHistory();
                history.setId(UUID.randomUUID());
                history.setOrderId(locked.getId());
                history.setStatus(MaithilConstants.ORDER_CANCELLED);
                history.setRemarks("Auto-cancelled unpaid pending order older than " + cutoffMinutes + " minutes");
                history.setChangedBy("BATCH_SYSTEM");
                statusHistoryRepository.save(history);

                orderEventBridge.publishOrderCancelled(locked,
                        "Auto-cancelled unpaid pending order after " + cutoffMinutes + " minutes");
                cancelledIds.add(locked.getId().toString());
            }
        }

        String msg = (dryRun ? "[DRY RUN] Found " : "Cancelled ")
                + cancelledIds.size() + " unpaid pending orders older than " + cutoffMinutes + "m";
        return BatchJobExecutionResult.ok(msg, cancelledIds.size(), Map.of(
                "dryRun", dryRun,
                "timeoutMinutes", cutoffMinutes,
                "cutoffMinutes", cutoffMinutes,
                "matchedOrders", cancelledIds
        ));
    }

    @Override
    public String getDescription() {
        return "Cancels unpaid pending orders older than timeoutMinutes/cutoffMinutes (default 30), releases stock, and records status history";
    }
}
