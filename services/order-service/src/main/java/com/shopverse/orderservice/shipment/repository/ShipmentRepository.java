package com.shopverse.orderservice.shipment.repository;

import com.shopverse.orderservice.shipment.entity.Shipment;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ShipmentRepository extends JpaRepository<Shipment, Long>, JpaSpecificationExecutor<Shipment> {

    Optional<Shipment> findByTrackingNumber(String trackingNumber);

    Optional<Shipment> findByOrderNumber(String orderNumber);

    Optional<Shipment> findByOrderId(Long orderId);

    Optional<Shipment> findByShipmentNumber(String shipmentNumber);

    Page<Shipment> findByUserId(Long userId, Pageable pageable);

    boolean existsByOrderNumber(String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shipment s WHERE s.trackingNumber = :trackingNumber")
    Optional<Shipment> findByTrackingNumberWithLock(@Param("trackingNumber") String trackingNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shipment s WHERE s.orderNumber = :orderNumber")
    Optional<Shipment> findByOrderNumberWithLock(@Param("orderNumber") String orderNumber);

    long countByStatus(com.shopverse.orderservice.shipment.entity.ShipmentStatus status);

    @Query("SELECT s.carrier, COUNT(s) FROM Shipment s GROUP BY s.carrier ORDER BY s.carrier ASC")
    List<Object[]> summarizeByCarrier();
}
