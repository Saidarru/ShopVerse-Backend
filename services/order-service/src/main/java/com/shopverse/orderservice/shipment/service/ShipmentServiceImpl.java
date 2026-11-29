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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ShipmentServiceImpl implements ShipmentService {

    private static final Logger log = LoggerFactory.getLogger(ShipmentServiceImpl.class);

    private final ShipmentRepository shipmentRepository;
    private final ShipmentTrackingEventRepository trackingEventRepository;
    private final OrderRepository orderRepository;
    private final CarrierTrackingAdapter carrierAdapter;
    private final ShipmentNotificationService notificationService;
    private final com.shopverse.orderservice.service.AdminAuditLogService adminAuditLogService;

    public ShipmentServiceImpl(
            ShipmentRepository shipmentRepository,
            ShipmentTrackingEventRepository trackingEventRepository,
            OrderRepository orderRepository,
            CarrierTrackingAdapter carrierAdapter,
            ShipmentNotificationService notificationService) {
        this(shipmentRepository, trackingEventRepository, orderRepository, carrierAdapter, notificationService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ShipmentServiceImpl(
            ShipmentRepository shipmentRepository,
            ShipmentTrackingEventRepository trackingEventRepository,
            OrderRepository orderRepository,
            CarrierTrackingAdapter carrierAdapter,
            ShipmentNotificationService notificationService,
            com.shopverse.orderservice.service.AdminAuditLogService adminAuditLogService) {
        this.shipmentRepository = shipmentRepository;
        this.trackingEventRepository = trackingEventRepository;
        this.orderRepository = orderRepository;
        this.carrierAdapter = carrierAdapter;
        this.notificationService = notificationService;
        this.adminAuditLogService = adminAuditLogService;
    }

    @Override
    @Transactional
    public ShipmentResponse createShipmentForOrder(
            Long orderId,
            String orderNumber,
            Long userId,
            String recipientName,
            String shippingAddress,
            String carrier) {

        // Idempotency check: exactly one shipment per order
        Optional<Shipment> existing = shipmentRepository.findByOrderNumber(orderNumber);
        if (existing.isPresent()) {
            log.info("Shipment already exists for order {}: shipmentNumber={}. Returning idempotent response.",
                    orderNumber, existing.get().getShipmentNumber());
            return ShipmentResponse.fromEntity(existing.get());
        }

        String effectiveCarrier = (carrier != null && !carrier.isBlank()) ? carrier.toUpperCase() : "STANDARD_COURIER";
        String trackingNumber = carrierAdapter.generateTrackingNumber(effectiveCarrier);
        String shipmentNumber = "SHP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        LocalDateTime estimatedDelivery = LocalDateTime.now().plusDays(3);

        Shipment shipment = Shipment.create(
                shipmentNumber,
                orderId,
                orderNumber,
                userId,
                effectiveCarrier,
                trackingNumber,
                recipientName != null ? recipientName : "Customer",
                shippingAddress != null ? shippingAddress : "Standard Shipping",
                estimatedDelivery
        );

        Shipment savedShipment;
        try {
            savedShipment = shipmentRepository.save(shipment);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent creation caught by unique constraint on order_id / order_number
            log.warn("Concurrent duplicate shipment creation for order {}. Fetching existing record.", orderNumber);
            return ShipmentResponse.fromEntity(shipmentRepository.findByOrderNumber(orderNumber)
                    .orElseThrow(() -> new IllegalStateException("Failed to retrieve shipment after concurrent creation", ex)));
        }

        // Record initial creation audit event
        String initEventId = "EVT-INIT-" + shipmentNumber;
        ShipmentTrackingEvent initEvent = ShipmentTrackingEvent.create(
                savedShipment.getId(),
                initEventId,
                "SHIPMENT_CREATED",
                ShipmentStatus.PENDING,
                LocalDateTime.now(),
                effectiveCarrier,
                "Fulfillment Facility",
                "Shipment record created and awaiting carrier pickup",
                TrackingProcessingStatus.PROCESSED
        );
        trackingEventRepository.save(initEvent);

        log.info("Created shipment {} for order {} with tracking {}",
                shipmentNumber, orderNumber, trackingNumber);

        if (adminAuditLogService != null) {
            adminAuditLogService.record(
                    "SHIPMENT_CREATED",
                    "SHIPMENT",
                    "SHIPMENT",
                    trackingNumber,
                    null,
                    "shipmentNumber=" + shipmentNumber + ",order=" + orderNumber + ",carrier=" + effectiveCarrier + ",status=PENDING",
                    "Shipment created"
            );
        }

        return ShipmentResponse.fromEntity(savedShipment);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentResponse getShipmentByTrackingNumber(String trackingNumber, Long currentUserId, boolean isAdmin) {
        Shipment shipment = shipmentRepository.findByTrackingNumber(trackingNumber)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment not found for tracking number: " + trackingNumber));
        validateOwnership(shipment, currentUserId, isAdmin);
        return ShipmentResponse.fromEntity(shipment);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentResponse getShipmentByOrderNumber(String orderNumber, Long currentUserId, boolean isAdmin) {
        Shipment shipment = shipmentRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment not found for order number: " + orderNumber));
        validateOwnership(shipment, currentUserId, isAdmin);
        return ShipmentResponse.fromEntity(shipment);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentHistoryResponse getShipmentHistory(String trackingNumber, Long currentUserId, boolean isAdmin) {
        Shipment shipment = shipmentRepository.findByTrackingNumber(trackingNumber)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment not found for tracking number: " + trackingNumber));
        validateOwnership(shipment, currentUserId, isAdmin);

        List<ShipmentTrackingEvent> events = trackingEventRepository.findByShipmentIdOrderByEventTimestampAsc(shipment.getId());
        List<ShipmentTrackingEventResponse> eventResponses = events.stream()
                .map(ShipmentTrackingEventResponse::fromEntity)
                .toList();

        return new ShipmentHistoryResponse(ShipmentResponse.fromEntity(shipment), eventResponses);
    }

    @Override
    @Transactional
    public ShipmentTrackingEventResponse ingestTrackingEvent(String trackingNumber, IngestTrackingEventRequest request) {
        // 1. External Event ID Deduplication Guard (Check before acquiring lock)
        Optional<ShipmentTrackingEvent> existingEvent = trackingEventRepository.findByExternalEventId(request.externalEventId());
        if (existingEvent.isPresent()) {
            log.info("Duplicate tracking event [{}] received for tracking {}. Returning existing record without state transition.",
                    request.externalEventId(), trackingNumber);
            return ShipmentTrackingEventResponse.fromEntity(existingEvent.get());
        }

        // 2. Pessimistic Write Lock on Shipment to serialize concurrent events on same shipment
        Shipment shipment = shipmentRepository.findByTrackingNumberWithLock(trackingNumber)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment not found for tracking number: " + trackingNumber));

        ShipmentStatus currentStatus = shipment.getStatus();
        ShipmentStatus incomingStatus = request.status();

        log.info("Processing tracking event [{}]: tracking={}, currentStatus={}, incomingStatus={}, eventTime={}",
                request.externalEventId(), trackingNumber, currentStatus, incomingStatus, request.eventTimestamp());

        // 3. Evaluate State Transitions & Monotonicity Guards
        TrackingProcessingStatus processingStatus;
        boolean performStateTransition = false;

        if (currentStatus == incomingStatus) {
            // Idempotent same-state event
            processingStatus = TrackingProcessingStatus.PROCESSED;
            log.info("Shipment {} is already in status {}. Idempotent event recorded.", trackingNumber, incomingStatus);
        } else if (currentStatus == ShipmentStatus.DELIVERED) {
            // Case Study 5: Monotonic Guard on DELIVERED terminal delivery state
            if (incomingStatus.isForwardTransit()) {
                // Out-of-order event arrived after delivery! (e.g. driver scanned in dead zone)
                log.warn("Late out-of-order event [{}] ({}) arrived for already DELIVERED shipment {}. Preserving DELIVERED status.",
                        request.externalEventId(), incomingStatus, trackingNumber);
                processingStatus = TrackingProcessingStatus.IGNORED_OUT_OF_ORDER;
            } else if (incomingStatus == ShipmentStatus.RETURN_INITIATED) {
                // Customer returns delivered package
                processingStatus = TrackingProcessingStatus.PROCESSED;
                performStateTransition = true;
            } else {
                log.warn("Invalid event [{}] ({}) rejected for DELIVERED shipment {}",
                        request.externalEventId(), incomingStatus, trackingNumber);
                processingStatus = TrackingProcessingStatus.REJECTED_INVALID;
                saveTrackingEvent(shipment.getId(), request, processingStatus);
                throw new InvalidShipmentStateException("Delivered shipment cannot transition to " + incomingStatus);
            }
        } else if (currentStatus.isTerminal()) {
            // Terminal RETURNED or CANCELLED
            log.warn("Event [{}] ({}) rejected for terminal shipment {} (status={})",
                    request.externalEventId(), incomingStatus, trackingNumber, currentStatus);
            processingStatus = TrackingProcessingStatus.REJECTED_INVALID;
            saveTrackingEvent(shipment.getId(), request, processingStatus);
            throw new InvalidShipmentStateException("Terminal shipment in status " + currentStatus + " cannot accept event " + incomingStatus);
        } else if (currentStatus.isForwardTransit() && incomingStatus.isForwardTransit()) {
            // Forward transit progression evaluation
            if (incomingStatus.getRank() < currentStatus.getRank()) {
                // Out-of-order regression attempt! (e.g. current = OUT_FOR_DELIVERY [5], event = IN_TRANSIT [4])
                log.warn("Out-of-order event [{}] ({}, rank {}) arrived for shipment {} in higher state ({}, rank {}). Status will NOT regress.",
                        request.externalEventId(), incomingStatus, incomingStatus.getRank(), trackingNumber, currentStatus, currentStatus.getRank());
                processingStatus = TrackingProcessingStatus.IGNORED_OUT_OF_ORDER;
            } else {
                // Forward progression: validate valid transition
                if (currentStatus.canTransitionTo(incomingStatus)) {
                    processingStatus = TrackingProcessingStatus.PROCESSED;
                    performStateTransition = true;
                } else {
                    log.warn("Illegal forward transition from {} to {} for shipment {}", currentStatus, incomingStatus, trackingNumber);
                    processingStatus = TrackingProcessingStatus.REJECTED_INVALID;
                    saveTrackingEvent(shipment.getId(), request, processingStatus);
                    throw new InvalidShipmentStateException("Cannot transition shipment from " + currentStatus + " to " + incomingStatus);
                }
            }
        } else {
            // Exception or delivery failure transitions
            if (currentStatus.canTransitionTo(incomingStatus)) {
                processingStatus = TrackingProcessingStatus.PROCESSED;
                performStateTransition = true;
            } else {
                log.warn("Illegal state transition from {} to {} for shipment {}", currentStatus, incomingStatus, trackingNumber);
                processingStatus = TrackingProcessingStatus.REJECTED_INVALID;
                saveTrackingEvent(shipment.getId(), request, processingStatus);
                throw new InvalidShipmentStateException("Cannot transition shipment from " + currentStatus + " to " + incomingStatus);
            }
        }

        // 4. Apply State Transition if valid
        if (performStateTransition) {
            shipment.transitionTo(incomingStatus, request.eventTimestamp());
            shipmentRepository.save(shipment);
            log.info("Shipment {} transitioned from {} to {}", trackingNumber, currentStatus, incomingStatus);

            // Synchronize Order status
            synchronizeOrderStatus(shipment, incomingStatus);

            // Dispatch customer notification (safe: does not roll back transaction if notification fails)
            notificationService.notifyShipmentEvent(shipment, incomingStatus, request.description());
        }

        // 5. Persist Immutable Tracking Event Audit Record
        ShipmentTrackingEvent savedEvent = saveTrackingEvent(shipment.getId(), request, processingStatus);

        if (adminAuditLogService != null && processingStatus == TrackingProcessingStatus.PROCESSED) {
            adminAuditLogService.record(
                    "SHIPMENT_EVENT_INGESTED",
                    "SHIPMENT",
                    "SHIPMENT",
                    trackingNumber,
                    "status=" + currentStatus,
                    "status=" + incomingStatus + ",event=" + request.externalEventId(),
                    request.description() != null ? request.description() : "Carrier tracking event ingested"
            );
        }

        return ShipmentTrackingEventResponse.fromEntity(savedEvent);
    }

    private ShipmentTrackingEvent saveTrackingEvent(Long shipmentId, IngestTrackingEventRequest request, TrackingProcessingStatus processingStatus) {
        ShipmentTrackingEvent event = ShipmentTrackingEvent.create(
                shipmentId,
                request.externalEventId(),
                "CARRIER_UPDATE",
                request.status(),
                request.eventTimestamp(),
                request.carrier(),
                request.location(),
                request.description(),
                processingStatus
        );
        try {
            return trackingEventRepository.save(event);
        } catch (DataIntegrityViolationException ex) {
            // Handle race condition on external_event_id unique constraint
            log.warn("Concurrent duplicate external event ID {}. Returning existing record.", request.externalEventId());
            return trackingEventRepository.findByExternalEventId(request.externalEventId())
                    .orElse(event);
        }
    }

    private void synchronizeOrderStatus(Shipment shipment, ShipmentStatus newStatus) {
        if (newStatus == ShipmentStatus.PICKED_UP || newStatus == ShipmentStatus.IN_TRANSIT) {
            orderRepository.findByOrderNumber(shipment.getOrderNumber()).ifPresent(order -> {
                if (order.getStatus() == OrderStatus.CONFIRMED || order.getStatus() == OrderStatus.PROCESSING) {
                    order.setStatus(OrderStatus.SHIPPED, "SHIPMENT_DISPATCHED");
                    orderRepository.save(order);
                    log.info("Synchronized order {} status to SHIPPED", order.getOrderNumber());
                }
            });
        } else if (newStatus == ShipmentStatus.DELIVERED) {
            orderRepository.findByOrderNumber(shipment.getOrderNumber()).ifPresent(order -> {
                if (order.getStatus() != OrderStatus.DELIVERED) {
                    order.setStatus(OrderStatus.DELIVERED, "SHIPMENT_DELIVERED");
                    orderRepository.save(order);
                    log.info("Synchronized order {} status to DELIVERED", order.getOrderNumber());
                }
            });
        }
    }

    @Override
    @Transactional
    public void cancelShipmentForOrder(String orderNumber, String reason) {
        Optional<Shipment> shipmentOpt = shipmentRepository.findByOrderNumber(orderNumber);
        if (shipmentOpt.isEmpty()) {
            return;
        }

        Shipment shipment = shipmentOpt.get();
        if (shipment.getStatus() == ShipmentStatus.CANCELLED) {
            return;
        }

        if (shipment.getStatus() != ShipmentStatus.PENDING && shipment.getStatus() != ShipmentStatus.READY_FOR_PICKUP) {
            throw new InvalidShipmentStateException("Cannot cancel order " + orderNumber + ": shipment is already " + shipment.getStatus());
        }

        shipment.cancel(reason);
        shipmentRepository.save(shipment);

        String cancelEventId = "EVT-CANCEL-" + UUID.randomUUID().toString().substring(0, 8);
        ShipmentTrackingEvent cancelEvent = ShipmentTrackingEvent.create(
                shipment.getId(),
                cancelEventId,
                "SHIPMENT_CANCELLED",
                ShipmentStatus.CANCELLED,
                LocalDateTime.now(),
                shipment.getCarrier(),
                "Fulfillment Facility",
                "Shipment cancelled: " + reason,
                TrackingProcessingStatus.PROCESSED
        );
        trackingEventRepository.save(cancelEvent);

        log.info("Cancelled shipment {} for order {}: reason={}", shipment.getShipmentNumber(), orderNumber, reason);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isShipmentDispatched(String orderNumber) {
        Optional<Shipment> shipmentOpt = shipmentRepository.findByOrderNumber(orderNumber);
        if (shipmentOpt.isEmpty()) {
            return false;
        }
        ShipmentStatus status = shipmentOpt.get().getStatus();
        return status == ShipmentStatus.PICKED_UP ||
                status == ShipmentStatus.IN_TRANSIT ||
                status == ShipmentStatus.OUT_FOR_DELIVERY ||
                status == ShipmentStatus.DELIVERED;
    }

    private void validateOwnership(Shipment shipment, Long currentUserId, boolean isAdmin) {
        if (!isAdmin && !shipment.getUserId().equals(currentUserId)) {
            throw new ShipmentAccessDeniedException("You do not have permission to access this shipment");
        }
    }
}
