package in.maithilart.order.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.order.entity.Order;
import in.maithilart.order.repository.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Component("dailyOrderReconciliationSummaryJob")
public class DailyOrderReconciliationSummaryJob implements MaithilBatchJob {

    private final OrderRepository orderRepository;

    public DailyOrderReconciliationSummaryJob(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int lookbackDays = BatchParamHelper.getInt(parameters, "lookbackDays", 1);
        Instant since = Instant.now().minus(lookbackDays, ChronoUnit.DAYS);

        List<Order> recentOrders = orderRepository.findAll().stream()
                .filter(o -> o.getCreatedAt() != null && !o.getCreatedAt().isBefore(since))
                .toList();

        long cancelledCount = recentOrders.stream()
                .filter(o -> MaithilConstants.ORDER_CANCELLED.equals(o.getStatus()))
                .count();
        long paidCount = recentOrders.stream()
                .filter(o -> MaithilConstants.PAYMENT_SUCCESS.equals(o.getPaymentStatus()))
                .count();
        BigDecimal grossAmount = recentOrders.stream()
                .filter(o -> !MaithilConstants.ORDER_CANCELLED.equals(o.getStatus()))
                .map(Order::getTotalAmount)
                .filter(a -> a != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> summary = Map.of(
                "lookbackDays", lookbackDays,
                "totalOrders", recentOrders.size(),
                "paidOrders", paidCount,
                "cancelledOrders", cancelledCount,
                "grossRevenueInr", grossAmount
        );

        return BatchJobExecutionResult.ok(
                "Order reconciliation summary: " + recentOrders.size() + " orders, INR " + grossAmount,
                recentOrders.size(),
                summary
        );
    }

    @Override
    public String getDescription() {
        return "Generates daily order count, paid/cancelled split, and GMV revenue reconciliation summary";
    }
}
