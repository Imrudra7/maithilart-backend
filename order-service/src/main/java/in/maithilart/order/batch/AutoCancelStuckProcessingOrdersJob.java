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

@Component("autoCancelStuckProcessingOrdersJob")
public class AutoCancelStuckProcessingOrdersJob implements MaithilBatchJob {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository statusHistoryRepository;
    private final OrderEventBridge orderEventBridge;

    public AutoCancelStuckProcessingOrdersJob(OrderRepository orderRepository,
                                              OrderStatusHistoryRepository statusHistoryRepository,
                                              OrderEventBridge orderEventBridge) {
        this.orderRepository = orderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.orderEventBridge = orderEventBridge;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int slaHours = BatchParamHelper.getInt(parameters, "slaHours", 72);
        boolean autoCancel = BatchParamHelper.getBoolean(parameters, "autoCancel", false);
        Instant cutoff = Instant.now().minus(slaHours, ChronoUnit.HOURS);

        String confirmed = String.valueOf(MaithilConstants.ORDER_CONFIRMED);
        String processing = String.valueOf(MaithilConstants.ORDER_PROCESSING);

        List<Order> stuckOrders = orderRepository.findAll().stream()
                .filter(o -> confirmed.equals(o.getStatus()) || processing.equals(o.getStatus()))
                .filter(o -> o.getUpdatedAt() != null && o.getUpdatedAt().isBefore(cutoff))
                .toList();

        if (autoCancel) {
            for (Order order : stuckOrders) {
                order.setStatus(MaithilConstants.ORDER_CANCELLED);
                orderRepository.save(order);

                OrderStatusHistory history = new OrderStatusHistory();
                history.setId(UUID.randomUUID());
                history.setOrderId(order.getId());
                history.setStatus(MaithilConstants.ORDER_CANCELLED);
                history.setRemarks("Auto-cancelled stuck processing order exceeding " + slaHours + "h SLA");
                history.setChangedBy("BATCH_SYSTEM");
                statusHistoryRepository.save(history);

                orderEventBridge.publishOrderCancelled(order,
                        "Auto-cancelled stuck processing order exceeding " + slaHours + "h SLA");
            }
        }

        String action = autoCancel ? "Cancelled" : "Flagged (SLA alert)";
        return BatchJobExecutionResult.ok(
                action + " " + stuckOrders.size() + " stuck orders exceeding " + slaHours + "h SLA",
                stuckOrders.size(),
                Map.of(
                        "slaHours", slaHours,
                        "autoCancel", autoCancel,
                        "stuckOrderIds", stuckOrders.stream().map(o -> o.getId().toString()).toList()
                )
        );
    }

    @Override
    public String getDescription() {
        return "Detects or cancels confirmed/processing orders stuck beyond slaHours (default 72h)";
    }
}
