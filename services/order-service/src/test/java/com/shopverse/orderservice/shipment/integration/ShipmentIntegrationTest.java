package com.shopverse.orderservice.shipment.integration;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.exception.InvalidOrderStateException;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.service.OrderPersistenceService;
import com.shopverse.orderservice.service.OrderService;
import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.dto.ShipmentHistoryResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentTrackingEventResponse;
import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.entity.TrackingProcessingStatus;
import com.shopverse.orderservice.shipment.repository.ShipmentRepository;
import com.shopverse.orderservice.shipment.repository.ShipmentTrackingEventRepository;
import com.shopverse.orderservice.shipment.service.ShipmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Shipment & Tracking Lifecycle Integration Test (H2 Test Profile)")
class ShipmentIntegrationTest {

    @Autowired
    private ShipmentService shipmentService;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private ShipmentTrackingEventRepository trackingEventRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderPersistenceService persistenceService;

    @Autowired
    private OrderService orderService;

    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    @Test
    @DisplayName("End-to-End Shipment Lifecycle: Auto-Creation, In-Transit Progression, Delivered Monotonicity & Cancellation Protection")
    void testEndToEndShipmentLifecycle() {
        String orderNumber = "ORD-INT-SHIP-" + System.currentTimeMillis();
        Order order = Order.create(
                orderNumber,
                "IDEM-" + orderNumber,
                "FINGERPRINT-" + orderNumber,
                55L,
                "alice@example.com",
                BigDecimal.valueOf(150.00),
                "USD",
                "456 Elm St, Seattle WA",
                "456 Elm St, Seattle WA",
                OrderStatus.PENDING_PAYMENT,
                "TEST"
        );
        Order savedOrder = orderRepository.save(order);

        // 1. Confirm order and verify automatic shipment creation
        persistenceService.confirmOrderAndSaga(savedOrder, orderNumber, null, "PAY-12345");

        Order confirmedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(confirmedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        Shipment shipment = shipmentRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PENDING);
        assertThat(shipment.getRecipientName()).isEqualTo("alice@example.com");
        assertThat(shipment.getShippingAddress()).isEqualTo("456 Elm St, Seattle WA");
        assertThat(shipment.getTrackingNumber()).isNotBlank();
        String trackingNumber = shipment.getTrackingNumber();

        // 2. Carrier updates: READY_FOR_PICKUP
        IngestTrackingEventRequest readyEvent = new IngestTrackingEventRequest(
                "EVT-READY-" + orderNumber, ShipmentStatus.READY_FOR_PICKUP,
                LocalDateTime.now(), "STANDARD_COURIER", "Seattle Fulfillment Hub", "Package packed and ready"
        );
        ShipmentTrackingEventResponse readyResp = shipmentService.ingestTrackingEvent(trackingNumber, readyEvent);
        assertThat(readyResp.processingStatus()).isEqualTo(TrackingProcessingStatus.PROCESSED);
        assertThat(readyResp.status()).isEqualTo(ShipmentStatus.READY_FOR_PICKUP);

        // 3. Carrier updates: PICKED_UP -> Order should synchronize to SHIPPED
        IngestTrackingEventRequest pickupEvent = new IngestTrackingEventRequest(
                "EVT-PICKUP-" + orderNumber, ShipmentStatus.PICKED_UP,
                LocalDateTime.now(), "STANDARD_COURIER", "Seattle Fulfillment Hub", "Package picked up by courier driver"
        );
        ShipmentTrackingEventResponse pickupResp = shipmentService.ingestTrackingEvent(trackingNumber, pickupEvent);
        assertThat(pickupResp.processingStatus()).isEqualTo(TrackingProcessingStatus.PROCESSED);
        assertThat(pickupResp.status()).isEqualTo(ShipmentStatus.PICKED_UP);

        Order shippedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(shippedOrder.getStatus()).isEqualTo(OrderStatus.SHIPPED);

        // 4. Verification of Cancellation Invariant: Dispatched order CANNOT be cancelled!
        assertThrows(InvalidOrderStateException.class, () ->
                orderService.cancelOrder(savedOrder.getId(), 55L, false, "Customer changed mind")
        );

        // 5. Carrier updates: IN_TRANSIT
        IngestTrackingEventRequest transitEvent = new IngestTrackingEventRequest(
                "EVT-TRANSIT-" + orderNumber, ShipmentStatus.IN_TRANSIT,
                LocalDateTime.now(), "STANDARD_COURIER", "Spokane Regional Sort Facility", "In transit to destination"
        );
        ShipmentTrackingEventResponse transitResp = shipmentService.ingestTrackingEvent(trackingNumber, transitEvent);
        assertThat(transitResp.processingStatus()).isEqualTo(TrackingProcessingStatus.PROCESSED);

        // 6. Carrier updates: OUT_FOR_DELIVERY
        IngestTrackingEventRequest outEvent = new IngestTrackingEventRequest(
                "EVT-OUT-" + orderNumber, ShipmentStatus.OUT_FOR_DELIVERY,
                LocalDateTime.now(), "STANDARD_COURIER", "Seattle Local Depot", "Out for delivery with courier driver"
        );
        ShipmentTrackingEventResponse outResp = shipmentService.ingestTrackingEvent(trackingNumber, outEvent);
        assertThat(outResp.processingStatus()).isEqualTo(TrackingProcessingStatus.PROCESSED);

        // 7. Carrier updates: DELIVERED -> Order updates to DELIVERED
        IngestTrackingEventRequest delivEvent = new IngestTrackingEventRequest(
                "EVT-DELIV-" + orderNumber, ShipmentStatus.DELIVERED,
                LocalDateTime.now(), "STANDARD_COURIER", "Customer Front Porch", "Delivered and signed by resident"
        );
        ShipmentTrackingEventResponse delivResp = shipmentService.ingestTrackingEvent(trackingNumber, delivEvent);
        assertThat(delivResp.processingStatus()).isEqualTo(TrackingProcessingStatus.PROCESSED);

        Order deliveredOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(deliveredOrder.getStatus()).isEqualTo(OrderStatus.DELIVERED);

        Shipment deliveredShipment = shipmentRepository.findByTrackingNumber(trackingNumber).orElseThrow();
        assertThat(deliveredShipment.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(deliveredShipment.getDeliveredAt()).isNotNull();

        // 8. Case Study 5 Verification: Late In-Transit Event arriving after delivery MUST NOT regress state!
        IngestTrackingEventRequest lateEvent = new IngestTrackingEventRequest(
                "EVT-LATE-" + orderNumber, ShipmentStatus.IN_TRANSIT,
                LocalDateTime.now().minusHours(2), "STANDARD_COURIER", "Cellular Dead Zone Hub", "Delayed transmission scan"
        );
        ShipmentTrackingEventResponse lateResp = shipmentService.ingestTrackingEvent(trackingNumber, lateEvent);
        assertThat(lateResp.processingStatus()).isEqualTo(TrackingProcessingStatus.IGNORED_OUT_OF_ORDER);

        // Shipment status remains strictly DELIVERED!
        Shipment currentShipment = shipmentRepository.findByTrackingNumber(trackingNumber).orElseThrow();
        assertThat(currentShipment.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);

        // 9. Repeated / Duplicate delivery event deduplication
        ShipmentTrackingEventResponse dupResp = shipmentService.ingestTrackingEvent(trackingNumber, delivEvent);
        assertThat(dupResp.externalEventId()).isEqualTo("EVT-DELIV-" + orderNumber);

        // 10. Audit history verification
        ShipmentHistoryResponse history = shipmentService.getShipmentHistory(trackingNumber, 55L, false);
        assertThat(history.shipment().status()).isEqualTo(ShipmentStatus.DELIVERED);
        // Includes: INIT, READY, PICKUP, TRANSIT, OUT, DELIV, LATE (all 7 recorded in audit log)
        assertThat(history.events()).hasSize(7);
    }
}
