package in.maithilart.payment.repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import in.maithilart.payment.entity.PaymentTransaction;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID>, JpaSpecificationExecutor<PaymentTransaction> {

	Optional<PaymentTransaction> findByPaymentIdAndUserId(UUID paymentId, UUID userId);

	Optional<PaymentTransaction> findByOrderId(UUID orderId);

	Boolean existsByOrderId(UUID orderId);

	Optional<PaymentTransaction> findByProviderPaymentId(String gatewayPaymentId);

	Optional<PaymentTransaction> findByProviderOrderId(String providerOrderId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT p FROM PaymentTransaction p WHERE p.providerOrderId = :providerOrderId")
	Optional<PaymentTransaction> findLockedByProviderOrderId(@Param("providerOrderId") String providerOrderId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT p FROM PaymentTransaction p WHERE p.paymentId = :paymentId")
	Optional<PaymentTransaction> findLockedByPaymentId(@Param("paymentId") UUID paymentId);

	long countByStatus(String status);

	@Query("SELECT COALESCE(SUM(p.amount), 0) FROM PaymentTransaction p WHERE p.status = :status")
	BigDecimal sumAmountByStatus(@Param("status") String status);
}
