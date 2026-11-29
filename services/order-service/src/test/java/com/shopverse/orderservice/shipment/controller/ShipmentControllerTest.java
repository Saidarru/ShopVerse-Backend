package com.shopverse.orderservice.shipment.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.config.SecurityConfig;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.exception.GlobalExceptionHandler;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.shipment.dto.CreateShipmentRequest;
import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.dto.ShipmentHistoryResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentTrackingEventResponse;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.entity.TrackingProcessingStatus;
import com.shopverse.orderservice.shipment.exception.ShipmentAccessDeniedException;
import com.shopverse.orderservice.shipment.exception.ShipmentNotFoundException;
import com.shopverse.orderservice.shipment.service.ShipmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ShipmentController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("ShipmentController WebMvc Slice Tests")
class ShipmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ShipmentService shipmentService;

    @MockitoBean
    private OrderRepository orderRepository;

    @Test
    @DisplayName("GET /api/v1/shipments/{trackingNumber} unauthenticated returns 401")
    void testGetShipment_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/api/v1/shipments/TRK-1001"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/v1/shipments/{trackingNumber} for owner returns 200")
    void testGetShipment_Owner_Returns200() throws Exception {
        ShipmentResponse response = new ShipmentResponse(
                1L, "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", ShipmentStatus.IN_TRANSIT, "Jane Doe", "123 Main St",
                LocalDateTime.now(), LocalDateTime.now().plusDays(2), null, null,
                LocalDateTime.now(), LocalDateTime.now()
        );
        when(shipmentService.getShipmentByTrackingNumber(eq("TRK-1001"), eq(42L), anyBoolean()))
                .thenReturn(response);

        mockMvc.perform(get("/api/v1/shipments/TRK-1001")
                        .with(jwt().jwt(j -> j.subject("42").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingNumber").value("TRK-1001"))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));
    }

    @Test
    @DisplayName("GET /api/v1/shipments/{trackingNumber} other customer returns 403")
    void testGetShipment_Forbidden_Returns403() throws Exception {
        when(shipmentService.getShipmentByTrackingNumber(eq("TRK-1001"), eq(99L), anyBoolean()))
                .thenThrow(new ShipmentAccessDeniedException("Access denied"));

        mockMvc.perform(get("/api/v1/shipments/TRK-1001")
                        .with(jwt().jwt(j -> j.subject("99").claim("role", "USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    @DisplayName("GET /api/v1/shipments/{trackingNumber} not found returns 404")
    void testGetShipment_NotFound_Returns404() throws Exception {
        when(shipmentService.getShipmentByTrackingNumber(eq("TRK-UNKNOWN"), anyLong(), anyBoolean()))
                .thenThrow(new ShipmentNotFoundException("Shipment not found"));

        mockMvc.perform(get("/api/v1/shipments/TRK-UNKNOWN")
                        .with(jwt().jwt(j -> j.subject("42").claim("role", "USER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Shipment Not Found"));
    }

    @Test
    @DisplayName("GET /api/v1/shipments/{trackingNumber}/tracking returns tracking history")
    void testGetShipmentHistory_Returns200() throws Exception {
        ShipmentResponse shipment = new ShipmentResponse(
                1L, "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-1001", ShipmentStatus.IN_TRANSIT, "Jane Doe", "123 Main St",
                LocalDateTime.now(), LocalDateTime.now().plusDays(2), null, null,
                LocalDateTime.now(), LocalDateTime.now()
        );
        ShipmentTrackingEventResponse event1 = new ShipmentTrackingEventResponse(
                1L, 1L, "EVT-1", "SHIPMENT_CREATED", ShipmentStatus.PENDING,
                LocalDateTime.now().minusDays(1), LocalDateTime.now().minusDays(1),
                "FEDEX", "Warehouse", "Created", TrackingProcessingStatus.PROCESSED
        );
        ShipmentTrackingEventResponse event2 = new ShipmentTrackingEventResponse(
                2L, 1L, "EVT-2", "CARRIER_UPDATE", ShipmentStatus.IN_TRANSIT,
                LocalDateTime.now(), LocalDateTime.now(),
                "FEDEX", "Chicago Hub", "In transit", TrackingProcessingStatus.PROCESSED
        );

        when(shipmentService.getShipmentHistory(eq("TRK-1001"), eq(42L), anyBoolean()))
                .thenReturn(new ShipmentHistoryResponse(shipment, List.of(event1, event2)));

        mockMvc.perform(get("/api/v1/shipments/TRK-1001/tracking")
                        .with(jwt().jwt(j -> j.subject("42").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipment.trackingNumber").value("TRK-1001"))
                .andExpect(jsonPath("$.events.length()").value(2))
                .andExpect(jsonPath("$.events[1].status").value("IN_TRANSIT"));
    }

    @Test
    @DisplayName("POST /api/v1/shipments creates shipment (Admin only)")
    void testCreateShipment_Admin_Returns201() throws Exception {
        Order order = mock(Order.class);
        when(order.getId()).thenReturn(10L);
        when(order.getOrderNumber()).thenReturn("ORD-1001");
        when(order.getUserId()).thenReturn(42L);
        when(order.getStatus()).thenReturn(OrderStatus.CONFIRMED);
        when(order.getShippingAddress()).thenReturn("123 Main St, Austin TX");
        when(orderRepository.findByOrderNumber("ORD-1001")).thenReturn(Optional.of(order));

        ShipmentResponse response = new ShipmentResponse(
                1L, "SHP-1", 10L, "ORD-1001", 42L, "FEDEX",
                "TRK-FDX-123", ShipmentStatus.PENDING, "Jane Doe", "123 Main St, Austin TX",
                null, LocalDateTime.now().plusDays(3), null, null,
                LocalDateTime.now(), LocalDateTime.now()
        );

        when(shipmentService.createShipmentForOrder(eq(10L), eq("ORD-1001"), eq(42L), anyString(), anyString(), anyString()))
                .thenReturn(response);

        CreateShipmentRequest request = new CreateShipmentRequest(
                "ORD-1001", "FEDEX", "Jane Doe", "123 Main St, Austin TX"
        );

        mockMvc.perform(post("/api/v1/shipments")
                        .with(jwt().jwt(j -> j.subject("1").claim("role", "ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.trackingNumber").value("TRK-FDX-123"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("POST /api/v1/shipments non-admin returns 403 Forbidden")
    void testCreateShipment_NonAdmin_Returns403() throws Exception {
        CreateShipmentRequest request = new CreateShipmentRequest(
                "ORD-1001", "FEDEX", "Jane Doe", "123 Main St, Austin TX"
        );

        mockMvc.perform(post("/api/v1/shipments")
                        .with(jwt().jwt(j -> j.subject("42").claim("role", "USER"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/shipments/{trackingNumber}/events ingests carrier event")
    void testIngestTrackingEvent_Returns200() throws Exception {
        IngestTrackingEventRequest request = new IngestTrackingEventRequest(
                "EVT-FEDEX-900", ShipmentStatus.OUT_FOR_DELIVERY, LocalDateTime.now(),
                "FEDEX", "Austin Local Facility", "Out for delivery on courier van"
        );

        ShipmentTrackingEventResponse response = new ShipmentTrackingEventResponse(
                5L, 1L, "EVT-FEDEX-900", "CARRIER_UPDATE", ShipmentStatus.OUT_FOR_DELIVERY,
                LocalDateTime.now(), LocalDateTime.now(), "FEDEX",
                "Austin Local Facility", "Out for delivery on courier van",
                TrackingProcessingStatus.PROCESSED
        );

        when(shipmentService.ingestTrackingEvent(eq("TRK-1001"), any(IngestTrackingEventRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/shipments/TRK-1001/events")
                        .with(jwt().jwt(j -> j.subject("1").claim("role", "ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalEventId").value("EVT-FEDEX-900"))
                .andExpect(jsonPath("$.processingStatus").value("PROCESSED"))
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"));
    }
}
