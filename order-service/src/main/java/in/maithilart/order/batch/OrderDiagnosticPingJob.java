package in.maithilart.order.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.order.repository.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;

@Component("orderDiagnosticPingJob")
public class OrderDiagnosticPingJob implements MaithilBatchJob {

    private final OrderRepository orderRepository;

    public OrderDiagnosticPingJob(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        long totalOrders = orderRepository.count();
        long pendingOrders = orderRepository.findByStatusOrderByCreatedAtDesc(MaithilConstants.ORDER_CREATED).size();

        return BatchJobExecutionResult.ok(
                "order-service batch pipeline healthy (totalOrders=" + totalOrders + ", pendingCreated=" + pendingOrders + ")",
                totalOrders,
                Map.of(
                        "service", "order-service",
                        "timestamp", Instant.now().toString(),
                        "totalOrders", totalOrders,
                        "pendingCreated", pendingOrders,
                        "receivedParameters", parameters != null ? parameters : Map.of()
                )
        );
    }

    @Override
    public String getDescription() {
        return "Read-only diagnostic/smoke-test job to verify batch-service to order-service connectivity";
    }
}
