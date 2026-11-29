package com.shopverse.orderservice.shipment.repository;

import com.shopverse.orderservice.shipment.entity.ShipmentTrackingEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ShipmentTrackingEventRepository extends JpaRepository<ShipmentTrackingEvent, Long> {

    Optional<ShipmentTrackingEvent> findByExternalEventId(String externalEventId);

    boolean existsByExternalEventId(String externalEventId);

    List<ShipmentTrackingEvent> findByShipmentIdOrderByEventTimestampAsc(Long shipmentId);
}
