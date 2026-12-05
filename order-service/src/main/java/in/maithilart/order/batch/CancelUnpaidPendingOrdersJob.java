package in.maithilart.order.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.order.entity.Order;
import in.maithilart.order.entity.OrderStatusHistory;
import in.maithilart.order.repository.OrderRepository;
import in.maithilart.order.repository.OrderStatusHistoryRepository;
import in.maithilart.order.util.OrderEventBridge;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component("cancelUnpaidPendingOrdersJob")
public class CancelUnpaidPendingOrdersJob implements MaithilBatchJob {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository statusHistoryRepository;
    private final OrderEventBridge orderEventBridge;

    public CancelUnpaidPendingOrdersJob(OrderRepository orderRepository,
                                        OrderStatusHistoryRepository statusHistoryRepository,
                                        OrderEventBridge orderEventBridge) {
        this.orderRepository = orderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.orderEventBridge = orderEventBridge;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int cutoffMinutes = BatchParamHelper.getInt(parameters, "cutoffMinutes", 30);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(cutoffMinutes, ChronoUnit.MINUTES);

        List<Order> candidates = orderRepository.findAll().stream()
                .filter(o -> MaithilConstants.PAYMENT_PENDING.equalsIgnoreCase(o.getPaymentStatus())
                        || MaithilConstants.PAYMENT_FAILED.equalsIgnoreCase(o.getPaymentStatus())
                        || MaithilConstants.ORDER_PAYMENT_FAILED.equalsIgnoreCase(o.getPaymentStatus()))
                .filter(o -> MaithilConstants.ORDER_CREATED.equals(o.getStatus())
                        || MaithilConstants.ORDER_PAYMENT_PENDING.equals(o.getStatus()))
                .filter(o -> o.getCreatedAt() != null && o.getCreatedAt().isBefore(cutoff))
                .toList();

        if (!dryRun) {
            for (Order order : candidates) {
                order.setStatus(MaithilConstants.ORDER_CANCELLED);
                order.setPaymentStatus(MaithilConstants.ORDER_PAYMENT_FAILED);
                orderRepository.save(order);

                OrderStatusHistory history = new OrderStatusHistory();
                history.setId(UUID.randomUUID());
                history.setOrderId(order.getId());
                history.setStatus(MaithilConstants.ORDER_CANCELLED);
                history.setRemarks("Auto-cancelled unpaid pending order older than " + cutoffMinutes + " minutes");
                history.setChangedBy("BATCH_SYSTEM");
                statusHistoryRepository.save(history);

                orderEventBridge.publishOrderCancelled(order,
                        "Auto-cancelled unpaid pending order after " + cutoffMinutes + " minutes");
            }
        }

        String msg = (dryRun ? "[DRY RUN] Found " : "Cancelled ")
                + candidates.size() + " unpaid pending orders older than " + cutoffMinutes + "m";
        return BatchJobExecutionResult.ok(msg, candidates.size(), Map.of(
                "dryRun", dryRun,
                "cutoffMinutes", cutoffMinutes,
                "matchedOrders", candidates.stream().map(o -> o.getId().toString()).toList()
        ));
    }

    @Override
    public String getDescription() {
        return "Cancels unpaid pending orders older than cutoffMinutes (default 30) and records status history";
    }
}
