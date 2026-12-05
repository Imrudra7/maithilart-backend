package in.maithilart.inventory.batch;

import in.maithilart.common.batch.BatchJobExecutionResult;
import in.maithilart.common.batch.BatchParamHelper;
import in.maithilart.common.batch.MaithilBatchJob;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.inventory.client.OrderClient;
import in.maithilart.inventory.client.dto.OrderResponse;
import in.maithilart.inventory.entity.StockMovement;
import in.maithilart.inventory.entity.VariantStock;
import in.maithilart.inventory.repository.StockMovementRepository;
import in.maithilart.inventory.repository.VariantStockRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component("releaseExpiredStockReservationsJob")
public class ReleaseExpiredStockReservationsJob implements MaithilBatchJob {

    private static final Logger log = LoggerFactory.getLogger(ReleaseExpiredStockReservationsJob.class);

    private final StockMovementRepository movementRepository;
    private final VariantStockRepository stockRepository;
    private final OrderClient orderClient;

    public ReleaseExpiredStockReservationsJob(StockMovementRepository movementRepository,
                                              VariantStockRepository stockRepository,
                                              OrderClient orderClient) {
        this.movementRepository = movementRepository;
        this.stockRepository = stockRepository;
        this.orderClient = orderClient;
    }

    @Override
    @Transactional
    public BatchJobExecutionResult execute(Map<String, Object> parameters) {
        int timeoutMinutes = Math.max(1, BatchParamHelper.getIntAny(
                parameters, 45, "reservationTtlMinutes", "reservationTimeoutMinutes"));
        boolean dryRun = BatchParamHelper.getBoolean(parameters, "dryRun", false);
        Instant cutoff = Instant.now().minus(timeoutMinutes, ChronoUnit.MINUTES);

        List<StockMovement> allMovements = movementRepository.findAll();

        Set<String> settledKeys = new HashSet<>();
        for (StockMovement m : allMovements) {
            if (m.getOrderId() != null && ("PAYMENT_CONFIRMED_DEDUCTION".equals(m.getMovementType())
                    || "ORDER_RELEASED".equals(m.getMovementType()))) {
                settledKeys.add(m.getOrderId() + ":" + m.getVariantId());
            }
        }

        List<StockMovement> expiredReservations = allMovements.stream()
                .filter(m -> "ORDER_RESERVED".equals(m.getMovementType()))
                .filter(m -> m.getOrderId() != null && m.getCreatedAt() != null && m.getCreatedAt().isBefore(cutoff))
                .filter(m -> !settledKeys.contains(m.getOrderId() + ":" + m.getVariantId()))
                .toList();

        int releasedCount = 0;

        for (StockMovement res : expiredReservations) {
            int qty = Math.abs(res.getQuantityDelta() != null ? res.getQuantityDelta() : 0);
            if (qty <= 0) {
                continue;
            }

            boolean shouldRelease = true;
            try {
                MaithilResponse<OrderResponse> orderResp = orderClient.getInternalOrder(res.getOrderId());
                if (orderResp != null && orderResp.getData() != null) {
                    String orderStatus = orderResp.getData().getStatus();
                    String payStatus = orderResp.getData().getPaymentStatus();
                    if (MaithilConstants.PAYMENT_SUCCESS.equalsIgnoreCase(payStatus)
                            || String.valueOf(MaithilConstants.ORDER_CONFIRMED).equals(orderStatus)
                            || String.valueOf(MaithilConstants.ORDER_PROCESSING).equals(orderStatus)
                            || MaithilConstants.ORDER_PACKED.equals(orderStatus)
                            || MaithilConstants.ORDER_SHIPPED.equals(orderStatus)
                            || MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT.equals(orderStatus)
                            || MaithilConstants.ORDER_STATUS_OUT_FOR_DELIVERY.equals(orderStatus)
                            || MaithilConstants.ORDER_DELIVERED.equals(orderStatus)) {
                        shouldRelease = false;
                    }
                }
            } catch (Exception ex) {
                log.warn("Could not verify order [{}] status; skipping release for safety: {}",
                        res.getOrderId(), ex.getMessage());
                shouldRelease = false;
            }

            if (!shouldRelease) {
                continue;
            }

            if (!dryRun) {
                int updated = stockRepository.releaseReservationAtomic(res.getVariantId(), qty);
                if (updated > 0) {
                    VariantStock after = stockRepository.findByVariantId(res.getVariantId()).orElse(null);
                    if (after != null) {
                        StockMovement releaseMov = new StockMovement();
                        releaseMov.setMovementId(UUID.randomUUID());
                        releaseMov.setProductId(after.getProductId());
                        releaseMov.setVariantId(after.getVariantId());
                        releaseMov.setOrderId(res.getOrderId());
                        releaseMov.setMovementType("ORDER_RELEASED");
                        releaseMov.setQuantityDelta(qty);
                        releaseMov.setAvailableBefore(after.getAvailableQuantity() - qty);
                        releaseMov.setAvailableAfter(after.getAvailableQuantity());
                        releaseMov.setReservedBefore(after.getReservedQuantity() + qty);
                        releaseMov.setReservedAfter(after.getReservedQuantity());
                        releaseMov.setReason("Expired reservation released after " + timeoutMinutes + " minutes");
                        releaseMov.setAdjustedBy("BATCH_SYSTEM");
                        movementRepository.save(releaseMov);
                    }
                    releasedCount++;
                }
            } else {
                releasedCount++;
            }
        }

        return BatchJobExecutionResult.ok(
                (dryRun ? "[DRY RUN] Would release " : "Released ") + releasedCount + " expired stock reservations",
                releasedCount,
                Map.of("reservationTtlMinutes", timeoutMinutes, "reservationTimeoutMinutes", timeoutMinutes,
                        "dryRun", dryRun, "candidates", expiredReservations.size())
        );
    }

    @Override
    public String getDescription() {
        return "Releases reserved stock for unpaid/cancelled orders past reservationTimeoutMinutes (default 45)";
    }
}
