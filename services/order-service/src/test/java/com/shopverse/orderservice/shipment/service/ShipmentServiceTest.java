package com.shopverse.orderservice.shipment.service;

import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.shipment.carrier.CarrierTrackingAdapter;
import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.dto.ShipmentHistoryResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentTrackingEventResponse;
import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.entity.ShipmentTrackingEvent;
import com.shopverse.orderservice.shipment.entity.TrackingProcessingStatus;
import com.shopverse.orderservice.shipment.exception.InvalidShipmentStateException;
import com.shopverse.orderservice.shipment.exception.ShipmentAccessDeniedException;
import com.shopverse.orderservice.shipment.exception.ShipmentNotFoundException;
import com.shopverse.orderservice.shipment.repository.ShipmentRepository;
import com.shopverse.orderservice.shipment.repository.ShipmentTrackingEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ShipmentService Unit Tests")
class ShipmentServiceTest {

    @Mock
    private ShipmentRepository shipmentRepository;

    @Mock
    private ShipmentTrackingEventRepository trackingEventRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CarrierTrackingAdapter carrierAdapter;

    @Mock
    private ShipmentNotificationService notificationService;

    private ShipmentServiceImpl shipmentService;

    @BeforeEach
    void setUp() {
        shipmentService = new ShipmentServiceImpl(
                shipmentRepository,
                trackingEventRepository,
                orderRepository,
                carrierAdapter,
                notificationService
        );
    }

    @Test
    @DisplayName("Create shipment for order succeeds and creates initial audit event")
    void testCreateShipmentForOrder_Success() {
        when(shipmentRepository.findByOrderNumber("ORD-1001")).thenReturn(Optional.empty());
        when(carrierAdapter.generateTrackingNumber("FEDEX")).thenReturn("TRK-FDX-123456");
        when(shipmentRepository.save(any(Shipment.class))).thenAnswer(inv -> inv.getArgument(0));

        ShipmentResponse response = shipmentService.createShipmentForOrder(
                10L, "ORD-1001", 42L, "Jane Doe", "123 Main St, Austin TX", "FEDEX"
        );

        assertNotNull(response);
        assertEquals("ORD-1001", response.orderNumber());
        assertEquals(42L, response.userId());
        assertEquals("TRK-FDX-123456", response.trackingNumber());
        assertEquals("FEDEX", response.carrier());
        assertEquals(ShipmentStatus.PENDING, response.status());

        verify(shipmentRepository).save(any(Shipment.class));
        verify(trackingEventRepository).save(any(ShipmentTrackingEvent.class));
    }

    @Test
    @DisplayName("Create shipment is idempotent when shipment already exists")
    void testCreateShipmentForOrder_Idempotent() {
        Shipment existing = Shipment.create(
                "SHP-EXISTING", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-FDX-123456", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        when(shipmentRepository.findByOrderNumber("ORD-1001")).thenReturn(Optional.of(existing));

        ShipmentResponse response = shipmentService.createShipmentForOrder(
                10L, "ORD-1001", 42L, "Jane Doe", "123 Main St", "FEDEX"
        );

        assertEquals("SHP-EXISTING", response.shipmentNumber());
        verify(shipmentRepository, never()).save(any(Shipment.class));
    }

    @Test
    @DisplayName("Sequential forward transit tracking events update shipment and order state")
    void testIngestTrackingEvent_SequentialForwardProgression() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        shipment.transitionTo(ShipmentStatus.READY_FOR_PICKUP, LocalDateTime.now());

        Order order = mock(Order.class);
        when(order.getStatus()).thenReturn(OrderStatus.CONFIRMED);
        when(orderRepository.findByOrderNumber("ORD-1001")).thenReturn(Optional.of(order));

        when(trackingEventRepository.findByExternalEventId("EVT-PICKUP-1")).thenReturn(Optional.empty());
        when(shipmentRepository.findByTrackingNumberWithLock("TRK-1001")).thenReturn(Optional.of(shipment));
        when(trackingEventRepository.save(any(ShipmentTrackingEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        IngestTrackingEventRequest request = new IngestTrackingEventRequest(
                "EVT-PICKUP-1", ShipmentStatus.PICKED_UP, LocalDateTime.now(),
                "FEDEX", "Austin Sorting Hub", "Package picked up by courier"
        );

        ShipmentTrackingEventResponse response = shipmentService.ingestTrackingEvent("TRK-1001", request);

        assertEquals(TrackingProcessingStatus.PROCESSED, response.processingStatus());
        assertEquals(ShipmentStatus.PICKED_UP, shipment.getStatus());
        assertNotNull(shipment.getDispatchedAt());

        verify(order).setStatus(OrderStatus.SHIPPED, "SHIPMENT_DISPATCHED");
        verify(orderRepository).save(order);
        verify(notificationService).notifyShipmentEvent(eq(shipment), eq(ShipmentStatus.PICKED_UP), any());
    }

    @Test
    @DisplayName("Duplicate external event ID returns existing event without transition or notification")
    void testIngestTrackingEvent_DuplicateExternalId_ReturnsExisting() {
        ShipmentTrackingEvent existingEvent = ShipmentTrackingEvent.create(
                1L, "EVT-DUP-999", "CARRIER_UPDATE", ShipmentStatus.IN_TRANSIT,
                LocalDateTime.now().minusHours(1), "FEDEX", "Hub", "In transit",
                TrackingProcessingStatus.PROCESSED
        );
        when(trackingEventRepository.findByExternalEventId("EVT-DUP-999")).thenReturn(Optional.of(existingEvent));

        IngestTrackingEventRequest request = new IngestTrackingEventRequest(
                "EVT-DUP-999", ShipmentStatus.IN_TRANSIT, LocalDateTime.now(),
                "FEDEX", "Hub", "In transit"
        );

        ShipmentTrackingEventResponse response = shipmentService.ingestTrackingEvent("TRK-1001", request);

        assertEquals("EVT-DUP-999", response.externalEventId());
        verify(shipmentRepository, never()).findByTrackingNumberWithLock(any());
        verify(notificationService, never()).notifyShipmentEvent(any(), any(), any());
    }

    @Test
    @DisplayName("Case Study 5: Late in-transit event after delivery preserves DELIVERED status without regression")
    void testIngestTrackingEvent_DeliveredShipment_LateInTransitIgnored() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        shipment.transitionTo(ShipmentStatus.DELIVERED, LocalDateTime.now().minusHours(2));

        when(trackingEventRepository.findByExternalEventId("EVT-LATE-TRANSIT")).thenReturn(Optional.empty());
        when(shipmentRepository.findByTrackingNumberWithLock("TRK-1001")).thenReturn(Optional.of(shipment));
        when(trackingEventRepository.save(any(ShipmentTrackingEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        IngestTrackingEventRequest request = new IngestTrackingEventRequest(
                "EVT-LATE-TRANSIT", ShipmentStatus.IN_TRANSIT, LocalDateTime.now().minusHours(3),
                "FEDEX", "Delayed Hub Scan", "Late buffered in-transit event"
        );

        ShipmentTrackingEventResponse response = shipmentService.ingestTrackingEvent("TRK-1001", request);

        assertEquals(TrackingProcessingStatus.IGNORED_OUT_OF_ORDER, response.processingStatus());
        assertEquals(ShipmentStatus.DELIVERED, shipment.getStatus()); // Must NOT regress!
        verify(notificationService, never()).notifyShipmentEvent(any(), any(), any());
    }

    @Test
    @DisplayName("Out-of-order event arriving when shipment is OUT_FOR_DELIVERY preserves status")
    void testIngestTrackingEvent_OutForDelivery_LateInTransitIgnored() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        shipment.transitionTo(ShipmentStatus.OUT_FOR_DELIVERY, LocalDateTime.now().minusMinutes(30));

        when(trackingEventRepository.findByExternalEventId("EVT-OUT-OF-ORDER")).thenReturn(Optional.empty());
        when(shipmentRepository.findByTrackingNumberWithLock("TRK-1001")).thenReturn(Optional.of(shipment));
        when(trackingEventRepository.save(any(ShipmentTrackingEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        IngestTrackingEventRequest request = new IngestTrackingEventRequest(
                "EVT-OUT-OF-ORDER", ShipmentStatus.IN_TRANSIT, LocalDateTime.now().minusHours(1),
                "FEDEX", "Local Hub", "Arrived at local hub"
        );

        ShipmentTrackingEventResponse response = shipmentService.ingestTrackingEvent("TRK-1001", request);

        assertEquals(TrackingProcessingStatus.IGNORED_OUT_OF_ORDER, response.processingStatus());
        assertEquals(ShipmentStatus.OUT_FOR_DELIVERY, shipment.getStatus()); // Must NOT regress to IN_TRANSIT
    }

    @Test
    @DisplayName("Invalid state transition throws InvalidShipmentStateException")
    void testIngestTrackingEvent_InvalidTransition_ThrowsException() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        shipment.cancel("User cancelled");

        when(trackingEventRepository.findByExternalEventId("EVT-ILLEGAL")).thenReturn(Optional.empty());
        when(shipmentRepository.findByTrackingNumberWithLock("TRK-1001")).thenReturn(Optional.of(shipment));

        IngestTrackingEventRequest request = new IngestTrackingEventRequest(
                "EVT-ILLEGAL", ShipmentStatus.IN_TRANSIT, LocalDateTime.now(),
                "FEDEX", "Hub", "In transit"
        );

        assertThrows(InvalidShipmentStateException.class, () ->
                shipmentService.ingestTrackingEvent("TRK-1001", request)
        );
    }

    @Test
    @DisplayName("Customer cannot access another customer's shipment")
    void testGetShipmentByTrackingNumber_AccessDenied() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        when(shipmentRepository.findByTrackingNumber("TRK-1001")).thenReturn(Optional.of(shipment));

        assertThrows(ShipmentAccessDeniedException.class, () ->
                shipmentService.getShipmentByTrackingNumber("TRK-1001", 999L, false)
        );
    }

    @Test
    @DisplayName("Admin can access any shipment")
    void testGetShipmentByTrackingNumber_AdminSuccess() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        when(shipmentRepository.findByTrackingNumber("TRK-1001")).thenReturn(Optional.of(shipment));

        ShipmentResponse response = shipmentService.getShipmentByTrackingNumber("TRK-1001", 999L, true);
        assertEquals("TRK-1001", response.trackingNumber());
    }

    @Test
    @DisplayName("Cancel shipment rejects cancellation if shipment is already dispatched")
    void testCancelShipmentForOrder_Dispatched_ThrowsException() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        shipment.transitionTo(ShipmentStatus.IN_TRANSIT, LocalDateTime.now());
        when(shipmentRepository.findByOrderNumber("ORD-1001")).thenReturn(Optional.of(shipment));

        assertThrows(InvalidShipmentStateException.class, () ->
                shipmentService.cancelShipmentForOrder("ORD-1001", "User cancelled")
        );
    }

    @Test
    @DisplayName("Cancel shipment succeeds if shipment is in PENDING state")
    void testCancelShipmentForOrder_Pending_Success() {
        Shipment shipment = Shipment.create(
                "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", "Jane Doe", "123 Main St", LocalDateTime.now().plusDays(3)
        );
        when(shipmentRepository.findByOrderNumber("ORD-1001")).thenReturn(Optional.of(shipment));

        shipmentService.cancelShipmentForOrder("ORD-1001", "User cancelled order");

        assertEquals(ShipmentStatus.CANCELLED, shipment.getStatus());
        assertEquals("User cancelled order", shipment.getCancelReason());
        verify(shipmentRepository).save(shipment);
        verify(trackingEventRepository).save(any(ShipmentTrackingEvent.class));
    }
}
