package com.shopverse.orderservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.UserAddressClient;
import com.shopverse.orderservice.client.dto.InternalUserAddressDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.AddressNotFoundException;
import com.shopverse.orderservice.exception.IdempotencyConflictException;
import com.shopverse.orderservice.exception.PricingConflictException;
import com.shopverse.orderservice.exception.UserServiceUnavailableException;
import com.shopverse.orderservice.repository.OrderInventoryReleaseOutboxRepository;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.service.OrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderSavedAddressCheckoutIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository sagaRepository;

    @Autowired
    private OrderOutboxRepository outboxRepository;

    @Autowired
    private OrderRefundOutboxRepository refundOutboxRepository;

    @Autowired
    private OrderInventoryReleaseOutboxRepository releaseOutboxRepository;

    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    @MockitoBean
    private UserAddressClient userAddressClient;

    @AfterEach
    void tearDown() {
        releaseOutboxRepository.deleteAll();
        refundOutboxRepository.deleteAll();
        outboxRepository.deleteAll();
        orderRepository.deleteAll();
        sagaRepository.deleteAll();
    }

    private void mockInventoryAndPayment(Long productId, BigDecimal price, Long userId) {
        ReservationResponse res = new ReservationResponse(
                "RES-" + productId, "ORD-TEST", productId, "Test Widget", "SKU-" + productId,
                price, 1, "RESERVED", LocalDateTime.now().plusMinutes(15), null, null, null
        );
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        when(paymentClient.processPayment(anyString(), any(), any()))
                .thenAnswer(inv -> {
                    var req = inv.getArgument(1, com.shopverse.orderservice.client.dto.PaymentRequestDto.class);
                    return new PaymentResponseDto(
                            "PAY-1", req.orderNumber(), userId, req.amount(), req.currency(),
                            "SUCCESS", "MOCK_CARD", "TXN-1", null
                    );
                });
    }

    @Test
    @DisplayName("Saved shippingAddressId resolves once and stores immutable snapshot unaffected by later address edits or deletion")
    void savedAddressCheckoutPersistsImmutableSnapshot() {
        Long userId = 6001L;
        Long shippingAddrId = 101L;
        mockInventoryAndPayment(10L, new BigDecimal("75.00"), userId);

        InternalUserAddressDto initialAddress = new InternalUserAddressDto(
                shippingAddrId, userId, "HOME", "Alice Original", "+1-555-001-1000",
                "100 Original Way", "Apt 1A", "Seattle", "WA", "98101", "US",
                true, true, "Alice Original, 100 Original Way, Apt 1A, Seattle, WA 98101, US (+1-555-001-1000)"
        );
        when(userAddressClient.resolveUserAddress(userId, shippingAddrId)).thenReturn(initialAddress);

        CreateOrderRequest req = new CreateOrderRequest(
                List.of(new OrderItemRequest(10L, 1)),
                null,
                null,
                new BigDecimal("75.00"),
                "USD",
                List.of(new ExpectedOrderItemRequest(10L, 1, new BigDecimal("75.00"))),
                shippingAddrId,
                null
        );

        OrderResponse created = orderService.createOrder(userId, "alice@shopverse.com", "idem-addr-1", req);

        assertThat(created.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(created.shippingAddressId()).isEqualTo(shippingAddrId);
        assertThat(created.billingAddressId()).isEqualTo(shippingAddrId);
        assertThat(created.shippingAddress()).contains("100 Original Way");
        assertThat(created.shippingAddressSnapshot()).isNotNull();
        assertThat(created.shippingAddressSnapshot().line1()).isEqualTo("100 Original Way");
        assertThat(created.shippingAddressSnapshot().recipientName()).isEqualTo("Alice Original");
        assertThat(created.billingAddressSnapshot()).isEqualTo(created.shippingAddressSnapshot());

        // Simulate address mutation and eventual deletion in User Service after order creation
        when(userAddressClient.resolveUserAddress(userId, shippingAddrId))
                .thenThrow(new AddressNotFoundException(shippingAddrId, "Deleted"));

        Order persisted = orderRepository.findByOrderNumber(created.orderNumber()).orElseThrow();
        OrderResponse reloaded = OrderResponse.fromEntity(persisted);
        assertThat(reloaded.shippingAddress()).contains("100 Original Way");
        assertThat(reloaded.shippingAddressSnapshot().line1()).isEqualTo("100 Original Way");
        assertThat(reloaded.billingAddressSnapshot().postalCode()).isEqualTo("98101");
    }

    @Test
    @DisplayName("Mixed saved shippingAddressId and different saved billingAddressId stores both immutable snapshots")
    void distinctSavedShippingAndBillingAddressesStoredSeparately() {
        Long userId = 6002L;
        mockInventoryAndPayment(11L, new BigDecimal("120.00"), userId);

        when(userAddressClient.resolveUserAddress(userId, 201L)).thenReturn(new InternalUserAddressDto(
                201L, userId, "HOME", "Bob Ship", "+1-555-201-0001",
                "201 Ship Blvd", null, "Austin", "TX", "78701", "US",
                true, false, "Bob Ship, 201 Ship Blvd, Austin, TX 78701, US (+1-555-201-0001)"
        ));
        when(userAddressClient.resolveUserAddress(userId, 202L)).thenReturn(new InternalUserAddressDto(
                202L, userId, "WORK", "Bob Bill", "+1-555-202-0002",
                "202 Billing Plaza", "Ste 9", "Dallas", "TX", "75201", "US",
                false, true, "Bob Bill, 202 Billing Plaza, Ste 9, Dallas, TX 75201, US (+1-555-202-0002)"
        ));

        CreateOrderRequest req = new CreateOrderRequest(
                List.of(new OrderItemRequest(11L, 1)),
                null, null,
                new BigDecimal("120.00"), "USD",
                List.of(new ExpectedOrderItemRequest(11L, 1, new BigDecimal("120.00"))),
                201L, 202L
        );

        OrderResponse resp = orderService.createOrder(userId, "bob@shopverse.com", "idem-addr-2", req);

        assertThat(resp.shippingAddressId()).isEqualTo(201L);
        assertThat(resp.billingAddressId()).isEqualTo(202L);
        assertThat(resp.shippingAddressSnapshot().city()).isEqualTo("Austin");
        assertThat(resp.billingAddressSnapshot().city()).isEqualTo("Dallas");
    }

    @Test
    @DisplayName("Missing or cross-user address returns 404 before reserving inventory")
    void invalidAddressAbortsBeforeInventoryReservation() throws Exception {
        Long userId = 6003L;
        when(userAddressClient.resolveUserAddress(userId, 888L))
                .thenThrow(new AddressNotFoundException(888L, "Saved address not found with ID: 888"));

        String payload = """
                {
                  "items": [{"productId": 10, "quantity": 1}],
                  "expectedTotalAmount": 50.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [{"productId": 10, "quantity": 1, "expectedUnitPrice": 50.00}],
                  "shippingAddressId": 888
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(j -> j.subject("6003").claim("email", "carol@shopverse.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "idem-404-addr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.addressId").value(888));

        verify(inventoryClient, never()).reserve(any());
        verify(paymentClient, never()).processPayment(anyString(), any(), any());
    }

    @Test
    @DisplayName("User Service outage returns 503 before reserving inventory")
    void userServiceUnavailableReturns503() throws Exception {
        when(userAddressClient.resolveUserAddress(6004L, 101L))
                .thenThrow(new UserServiceUnavailableException("User Service down"));

        String payload = """
                {
                  "items": [{"productId": 10, "quantity": 1}],
                  "expectedTotalAmount": 50.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [{"productId": 10, "quantity": 1, "expectedUnitPrice": 50.00}],
                  "shippingAddressId": 101
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(j -> j.subject("6004").claim("email", "dave@shopverse.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "idem-503-addr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));

        verify(inventoryClient, never()).reserve(any());
    }

    @Test
    @DisplayName("Validation rejects order request when neither shippingAddressId nor shippingAddress is supplied")
    void missingBothAddressIdAndInlineTextReturns400() throws Exception {
        String invalidPayload = """
                {
                  "items": [{"productId": 10, "quantity": 1}],
                  "expectedTotalAmount": 50.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [{"productId": 10, "quantity": 1, "expectedUnitPrice": 50.00}]
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(j -> j.subject("6005").claim("email", "erin@shopverse.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "idem-400-addr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("B7.3: Replaying exact same idempotencyKey after FAILED pricing conflict rejects cleanly with 409 without duplicating saga row")
    void replayAfterFailedPricingConflictRejectsWithoutDuplicateSagaRow() {
        Long userId = 6006L;
        String idempotencyKey = "idem-failed-replay-1";

        ReservationResponse res = new ReservationResponse(
                "RES-CONFLICT-6006", "ORD-CONF", 20L, "Dynamic Item", "SKU-20",
                new BigDecimal("120.00"), 1, "RESERVED", LocalDateTime.now().plusMinutes(15), null, null, null
        );
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);

        CreateOrderRequest staleRequest = new CreateOrderRequest(
                List.of(new OrderItemRequest(20L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(20L, 1, new BigDecimal("100.00")))
        );

        // Attempt 1 hits PricingConflictException and compensates cleanly (Saga FAILED)
        assertThatThrownBy(() -> orderService.createOrder(userId, "frank@shopverse.com", idempotencyKey, staleRequest))
                .isInstanceOf(PricingConflictException.class);

        OrderSaga sagaAfterFirst = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(sagaAfterFirst.getState()).isEqualTo(SagaState.FAILED);

        // Replay Attempt 2 with exact SAME idempotencyKey -> must NOT create a duplicate saga or re-reserve inventory
        assertThatThrownBy(() -> orderService.createOrder(userId, "frank@shopverse.com", idempotencyKey, staleRequest))
                .isInstanceOf(IdempotencyConflictException.class);

        verify(inventoryClient, times(1)).reserve(any(ReservationRequest.class));
        assertThat(sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)).isPresent();
    }
}
