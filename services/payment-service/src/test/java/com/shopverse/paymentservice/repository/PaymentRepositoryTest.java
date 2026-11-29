package com.shopverse.paymentservice.repository;

import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PaymentRepositoryTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Test
    @DisplayName("Should successfully persist and find payment by orderNumber and idempotencyKey")
    void shouldPersistAndFindPayment() {
        Payment payment = Payment.create(
                "PAY-001",
                "ORD-1001",
                42L,
                new BigDecimal("99.95"),
                "USD",
                "MOCK_CARD",
                "ORD-1001-PAY",
                PaymentStatus.PENDING
        );
        payment.markSuccess("TXN-12345");
        paymentRepository.saveAndFlush(payment);

        Optional<Payment> byOrder = paymentRepository.findByOrderNumber("ORD-1001");
        assertThat(byOrder).isPresent();
        assertThat(byOrder.get().getPaymentId()).isEqualTo("PAY-001");
        assertThat(byOrder.get().getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(byOrder.get().getProviderTransactionId()).isEqualTo("TXN-12345");

        Optional<Payment> byKey = paymentRepository.findByIdempotencyKey("ORD-1001-PAY");
        assertThat(byKey).isPresent();
        assertThat(byKey.get().getOrderNumber()).isEqualTo("ORD-1001");
    }

    @Test
    @DisplayName("Should enforce uniqueness constraint on idempotencyKey")
    void shouldEnforceUniqueIdempotencyKey() {
        Payment p1 = Payment.create("PAY-001", "ORD-1001", 42L, new BigDecimal("50.00"), "USD", "MOCK_CARD", "KEY-DUP", PaymentStatus.PENDING);
        paymentRepository.saveAndFlush(p1);

        Payment p2 = Payment.create("PAY-002", "ORD-1002", 43L, new BigDecimal("60.00"), "USD", "MOCK_CARD", "KEY-DUP", PaymentStatus.PENDING);
        assertThatThrownBy(() -> paymentRepository.saveAndFlush(p2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Should enforce uniqueness constraint on orderNumber")
    void shouldEnforceUniqueOrderNumber() {
        Payment p1 = Payment.create("PAY-001", "ORD-SAME", 42L, new BigDecimal("50.00"), "USD", "MOCK_CARD", "KEY-1", PaymentStatus.PENDING);
        paymentRepository.saveAndFlush(p1);

        Payment p2 = Payment.create("PAY-002", "ORD-SAME", 42L, new BigDecimal("50.00"), "USD", "MOCK_CARD", "KEY-2", PaymentStatus.PENDING);
        assertThatThrownBy(() -> paymentRepository.saveAndFlush(p2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
