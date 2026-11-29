package com.shopverse.paymentservice.repository;

import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByPaymentId(String paymentId);

    Optional<Payment> findByOrderNumber(String orderNumber);

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    Optional<Payment> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    Optional<Payment> findByGatewayOrderId(String gatewayOrderId);

    Optional<Payment> findByGatewayPaymentId(String gatewayPaymentId);

    Optional<Payment> findByRefundIdempotencyKey(String refundIdempotencyKey);


    List<Payment> findByStatusInAndPaymentDeadlineBefore(List<PaymentStatus> statuses, LocalDateTime deadline);

    List<Payment> findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(List<PaymentStatus> statuses, LocalDateTime deadline);

    @org.springframework.data.jpa.repository.Query("SELECT p FROM Payment p WHERE p.status = 'REFUND_PENDING' AND (p.lastReconciledAt IS NULL OR p.lastReconciledAt < :cutoff) ORDER BY p.createdAt ASC")
    List<Payment> findPendingRefundsForReconciliation(@org.springframework.data.repository.query.Param("cutoff") LocalDateTime cutoff, org.springframework.data.domain.Pageable pageable);

    List<Payment> findByStatusInOrderByCreatedAtDesc(List<PaymentStatus> statuses);

    Page<Payment> findByStatusIn(Collection<PaymentStatus> statuses, Pageable pageable);

    @Query("SELECT p.currency, p.status, COUNT(p), COALESCE(SUM(p.amount), 0) FROM Payment p GROUP BY p.currency, p.status ORDER BY p.currency ASC")
    List<Object[]> summarizeByCurrencyAndStatus();

    boolean existsByOrderNumber(String orderNumber);

    boolean existsByIdempotencyKey(String idempotencyKey);
}
