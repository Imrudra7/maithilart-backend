package in.maithilart.payment.repository;

import in.maithilart.payment.entity.PaymentRefund;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, UUID> {

    List<PaymentRefund> findByStatusIn(List<String> statuses);

    List<PaymentRefund> findByPaymentId(UUID paymentId);
}
