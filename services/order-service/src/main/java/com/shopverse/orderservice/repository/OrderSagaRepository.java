package com.shopverse.orderservice.repository;

import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.SagaState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderSagaRepository extends JpaRepository<OrderSaga, Long> {

    Optional<OrderSaga> findBySagaId(String sagaId);

    Optional<OrderSaga> findByOrderNumber(String orderNumber);

    Optional<OrderSaga> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    @Query("SELECT s FROM OrderSaga s WHERE s.state IN :states AND s.updatedAt < :cutoff AND s.retryCount < 5")
    List<OrderSaga> findStuckSagas(@Param("states") List<SagaState> states, @Param("cutoff") LocalDateTime cutoff);

    @Query("SELECT s FROM OrderSaga s WHERE s.state IN :states ORDER BY s.updatedAt ASC")
    Page<OrderSaga> findByStateIn(@Param("states") Collection<SagaState> states, Pageable pageable);

    @Query("SELECT COUNT(s) FROM OrderSaga s WHERE s.state IN :states")
    long countByStateIn(@Param("states") Collection<SagaState> states);
}

