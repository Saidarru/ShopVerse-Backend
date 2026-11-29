package com.shopverse.productservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.productservice.config.SecurityConfig;
import com.shopverse.productservice.dto.ReservationReleaseRequest;
import com.shopverse.productservice.dto.ReservationRequest;
import com.shopverse.productservice.dto.ReservationResponse;
import com.shopverse.productservice.entity.ReservationStatus;
import com.shopverse.productservice.exception.GlobalExceptionHandler;
import com.shopverse.productservice.exception.InsufficientStockException;
import com.shopverse.productservice.exception.InvalidProductOperationException;
import com.shopverse.productservice.exception.ResourceNotFoundException;
import com.shopverse.productservice.service.InventoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InventoryController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("test")
class InventoryControllerTest {

    private static final String VALID_KEY = "ShopVerseInternalServiceSecretKey12345!";

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private InventoryService inventoryService;

    private ReservationResponse createSampleResponse(String resId, ReservationStatus status) {
        return new ReservationResponse(
                resId,
                "ORD-12345",
                1L,
                "Sample Product",
                "SKU-SAMPLE",
                new BigDecimal("99.99"),
                2,
                status,
                LocalDateTime.now().plusMinutes(15),
                null,
                null,
                null
        );
    }

    @Test
    @DisplayName("Security: Missing X-Internal-Service-Key returns 403 Forbidden on reserve")
    void testReserve_MissingKey_Returns403() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 1L, 2, 15);

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Security: Invalid X-Internal-Service-Key returns 403 Forbidden on reserve")
    void testReserve_InvalidKey_Returns403() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 1L, 2, 15);

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .header("X-Internal-Service-Key", "WrongInternalSecretKey12345!")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Security: Missing X-Internal-Service-Key returns 403 Forbidden on confirm")
    void testConfirm_MissingKey_Returns403() throws Exception {
        mockMvc.perform(post("/api/v1/inventory/RES-100/confirm"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Security: Missing X-Internal-Service-Key returns 403 Forbidden on release")
    void testRelease_MissingKey_Returns403() throws Exception {
        mockMvc.perform(post("/api/v1/inventory/RES-100/release"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Security: Missing X-Internal-Service-Key returns 403 Forbidden on getReservation")
    void testGetReservation_MissingKey_Returns403() throws Exception {
        mockMvc.perform(get("/api/v1/inventory/RES-100"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/inventory/reserve - 201 Created on valid reservation")
    void testReserveSuccess() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 1L, 2, 15);
        ReservationResponse response = createSampleResponse("RES-100", ReservationStatus.RESERVED);

        when(inventoryService.reserve(any(ReservationRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/inventory/RES-100"))
                .andExpect(jsonPath("$.reservationId").value("RES-100"))
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.unitPrice").value(99.99));
    }

    @Test
    @DisplayName("POST /api/v1/inventory/reserve - 400 Bad Request on invalid quantity")
    void testReserveInvalidQuantity() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 1L, 0, 15);

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));
    }

    @Test
    @DisplayName("POST /api/v1/inventory/reserve - 404 Not Found if product missing")
    void testReserveProductNotFound() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 999L, 2, 15);

        when(inventoryService.reserve(any(ReservationRequest.class)))
                .thenThrow(new ResourceNotFoundException("Product with ID 999 not found"));

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"));
    }

    @Test
    @DisplayName("POST /api/v1/inventory/reserve - 400 Bad Request if product is INACTIVE")
    void testReserveProductInactive() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 1L, 2, 15);

        when(inventoryService.reserve(any(ReservationRequest.class)))
                .thenThrow(new InvalidProductOperationException("Product is not active for ordering"));

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));
    }

    @Test
    @DisplayName("POST /api/v1/inventory/reserve - 409 Conflict if stock is insufficient")
    void testReserveInsufficientStock() throws Exception {
        ReservationRequest request = new ReservationRequest("RES-100", "ORD-12345", 1L, 10, 15);

        when(inventoryService.reserve(any(ReservationRequest.class)))
                .thenThrow(new InsufficientStockException("Insufficient stock for product. Requested: 10, Available: 1"));

        mockMvc.perform(post("/api/v1/inventory/reserve")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Insufficient Stock"))
                .andExpect(jsonPath("$.type").value("https://api.shopverse.com/errors/insufficient-stock"));
    }

    @Test
    @DisplayName("POST /api/v1/inventory/{reservationId}/confirm - 200 OK")
    void testConfirmSuccess() throws Exception {
        ReservationResponse response = createSampleResponse("RES-100", ReservationStatus.CONFIRMED);
        when(inventoryService.confirm("RES-100")).thenReturn(response);

        mockMvc.perform(post("/api/v1/inventory/RES-100/confirm")
                        .header("X-Internal-Service-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value("RES-100"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    @DisplayName("POST /api/v1/inventory/{reservationId}/release - 200 OK")
    void testReleaseSuccess() throws Exception {
        ReservationResponse response = createSampleResponse("RES-100", ReservationStatus.RELEASED);
        when(inventoryService.release(eq("RES-100"), any())).thenReturn(response);

        ReservationReleaseRequest releaseReq = new ReservationReleaseRequest("ORDER_CANCELLED");

        mockMvc.perform(post("/api/v1/inventory/RES-100/release")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(releaseReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value("RES-100"))
                .andExpect(jsonPath("$.status").value("RELEASED"));
    }

    @Test
    @DisplayName("GET /api/v1/inventory/{reservationId} - 200 OK")
    void testGetReservationSuccess() throws Exception {
        ReservationResponse response = createSampleResponse("RES-100", ReservationStatus.RESERVED);
        when(inventoryService.getReservation("RES-100")).thenReturn(response);

        mockMvc.perform(get("/api/v1/inventory/RES-100")
                        .header("X-Internal-Service-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value("RES-100"))
                .andExpect(jsonPath("$.status").value("RESERVED"));
    }
}
