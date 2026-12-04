package in.maithilart.order.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.order.entity.Order;
import in.maithilart.order.entity.OrderStatusHistory;
import in.maithilart.order.repository.OrderRepository;
import in.maithilart.order.repository.OrderStatusHistoryRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component("autoCompleteDeliveredOrdersJob")
public class AutoCompleteDeliveredOrdersJob implements MaithilBatchJob {

    private static final String SETTLEMENT_ELIGIBLE = "SETTLEMENT_ELIGIBLE";

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository statusHistoryRepository;

    public AutoCompleteDeliveredOrdersJob(OrderRepository orderRepository,
                                          OrderStatusHistoryRepository statusHistoryRepository) {
        this.orderRepository = orderRepository;
        this.statusHistoryRepository = statusHistoryRepository;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int returnWindowDays = BatchParamHelper.getInt(parameters, "returnWindowDays", 7);
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(returnWindowDays, ChronoUnit.DAYS);

        List<Order> eligible = orderRepository.findByStatusOrderByCreatedAtDesc(MaithilConstants.ORDER_DELIVERED).stream()
                .filter(o -> o.getUpdatedAt() != null && o.getUpdatedAt().isBefore(cutoff))
                .filter(o -> !statusHistoryRepository.existsByOrderIdAndStatus(o.getId(), SETTLEMENT_ELIGIBLE))
                .toList();

        if (!dryRun) {
            for (Order order : eligible) {
                OrderStatusHistory history = new OrderStatusHistory();
                history.setId(UUID.randomUUID());
                history.setOrderId(order.getId());
                history.setStatus(SETTLEMENT_ELIGIBLE);
                history.setRemarks("Return window of " + returnWindowDays + " days completed; eligible for merchant settlement");
                history.setChangedBy("BATCH_SYSTEM");
                statusHistoryRepository.save(history);
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Found " : "Marked ") + eligible.size() + " delivered orders settlement-eligible",
                eligible.size(),
                Map.of("returnWindowDays", returnWindowDays, "dryRun", dryRun)
        );
    }

    @Override
    public String getDescription() {
        return "Marks delivered orders past returnWindowDays (default 7) as settlement-eligible";
    }
}
