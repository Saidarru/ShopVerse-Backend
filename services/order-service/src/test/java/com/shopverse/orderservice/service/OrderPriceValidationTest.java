package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PricingItemDiff;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.InventoryAllocationException;
import com.shopverse.orderservice.exception.PricingConflictException;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.util.RequestFingerprintUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "app.saga.recovery.enabled=false")
@ActiveProfiles("test")
class OrderPriceValidationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository sagaRepository;

    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    private ReservationResponse mockReservation(String resId, Long productId, String name, BigDecimal unitPrice, int qty) {
        return new ReservationResponse(
                resId, "ORD-TEST", productId, name, "SKU-" + productId,
                unitPrice, qty, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
    }

    private void mockPaymentSuccess(BigDecimal amount) {
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenAnswer(invocation -> {
                    PaymentRequestDto req = invocation.getArgument(1);
                    return new PaymentResponseDto(
                            "PAY-" + System.currentTimeMillis(),
                            req.orderNumber(),
                            req.userId(),
                            req.amount(),
                            req.currency(),
                            "SUCCESS",
                            "MOCK_CARD",
                            "TXN-SUCCESS",
                            null
                    );
                });
    }

    @Test
    @DisplayName("1. All prices unchanged -> Order created successfully with confirmed status and exact total")
    void testPricing_AllPricesUnchanged_Success() {
        Long userId = 2001L;
        String email = "buyer2001@shopverse.com";
        String idempotencyKey = "price-test-idem-2001";

        ReservationResponse res = mockReservation("RES-2001", 101L, "Widget", new BigDecimal("50.00"), 2);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        mockPaymentSuccess(new BigDecimal("100.00"));

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(101L, 2)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(101L, 2, new BigDecimal("50.00")))
        );

        OrderResponse response = orderService.createOrder(userId, email, idempotencyKey, request);

        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(response.totalAmount()).isEqualByComparingTo(new BigDecimal("100.00"));

        Order order = orderRepository.findByOrderNumber(response.orderNumber()).orElseThrow();
        assertThat(order.getTotalAmount()).isEqualByComparingTo(new BigDecimal("100.00"));

        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.COMPLETED);
    }

    @Test
    @DisplayName("2. One item price increases -> Throws PricingConflictException, releases reservations, aborts order creation")
    void testPricing_PriceIncreased_ThrowsConflictAndCompensates() {
        Long userId = 2002L;
        String email = "buyer2002@shopverse.com";
        String idempotencyKey = "price-test-idem-2002";

        // Current catalog price is $60.00, but customer reviewed $50.00
        ReservationResponse res = mockReservation("RES-2002", 102L, "Headphones", new BigDecimal("60.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(102L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(102L, 1, new BigDecimal("50.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getErrorCode()).isEqualTo("CHECKOUT_PRICE_CHANGED");
                    assertThat(pce.getExpectedTotalAmount()).isEqualByComparingTo(new BigDecimal("50.00"));
                    assertThat(pce.getActualTotalAmount()).isEqualByComparingTo(new BigDecimal("60.00"));
                    assertThat(pce.getCurrency()).isEqualTo("USD");
                    assertThat(pce.getChangedItems()).hasSize(1);
                    PricingItemDiff diff = pce.getChangedItems().get(0);
                    assertThat(diff.productId()).isEqualTo(102L);
                    assertThat(diff.changeType()).isEqualTo("PRICE_INCREASED");
                    assertThat(diff.expectedUnitPrice()).isEqualByComparingTo(new BigDecimal("50.00"));
                    assertThat(diff.actualUnitPrice()).isEqualByComparingTo(new BigDecimal("60.00"));
                });

        // Verify compensation was called and order was NOT persisted
        verify(inventoryClient, times(1)).release(eq("RES-2002"), anyString());
        verify(paymentClient, never()).processPayment(anyString(), any(), any());
        assertThat(orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)).isEmpty();
    }

    @Test
    @DisplayName("3. One item price decreases -> Throws PricingConflictException with PRICE_DECREASED")
    void testPricing_PriceDecreased_ThrowsConflictAndCompensates() {
        Long userId = 2003L;
        String email = "buyer2003@shopverse.com";
        String idempotencyKey = "price-test-idem-2003";

        // Current catalog price is $40.00, customer reviewed $50.00
        ReservationResponse res = mockReservation("RES-2003", 103L, "Smart Watch", new BigDecimal("40.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(103L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(103L, 1, new BigDecimal("50.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getErrorCode()).isEqualTo("CHECKOUT_PRICE_CHANGED");
                    assertThat(pce.getChangedItems()).hasSize(1);
                    PricingItemDiff diff = pce.getChangedItems().get(0);
                    assertThat(diff.productId()).isEqualTo(103L);
                    assertThat(diff.changeType()).isEqualTo("PRICE_DECREASED");
                });

        verify(inventoryClient, times(1)).release(eq("RES-2003"), anyString());
    }

    @Test
    @DisplayName("4. Two items change prices with equal net total -> Conflict detected with 2 diffs")
    void testPricing_TwoItemsPriceChangeNetTotalEqual_ConflictDetected() {
        Long userId = 2004L;
        String email = "buyer2004@shopverse.com";
        String idempotencyKey = "price-test-idem-2004";

        // Item 1: expected $50, actual $70 (+20). Item 2: expected $50, actual $30 (-20). Net total is 100 for both!
        ReservationResponse res1 = mockReservation("RES-2004-1", 104L, "Keyboard", new BigDecimal("70.00"), 1);
        ReservationResponse res2 = mockReservation("RES-2004-2", 105L, "Mousepad", new BigDecimal("30.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenReturn(res2);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(104L, 1), new OrderItemRequest(105L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(104L, 1, new BigDecimal("50.00")),
                        new ExpectedOrderItemRequest(105L, 1, new BigDecimal("50.00"))
                )
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getErrorCode()).isEqualTo("CHECKOUT_PRICE_CHANGED");
                    assertThat(pce.getChangedItems()).hasSize(2);
                    assertThat(pce.getChangedItems()).extracting(PricingItemDiff::changeType)
                            .containsExactlyInAnyOrder("PRICE_INCREASED", "PRICE_DECREASED");
                });

        verify(inventoryClient, times(1)).release(eq("RES-2004-1"), anyString());
        verify(inventoryClient, times(1)).release(eq("RES-2004-2"), anyString());
    }

    @Test
    @DisplayName("5. Missing item in requested items -> Throws PricingConflictException with ITEM_MISSING")
    void testPricing_MissingItem_ThrowsConflict() {
        Long userId = 2005L;
        String email = "buyer2005@shopverse.com";
        String idempotencyKey = "price-test-idem-2005";

        ReservationResponse res1 = mockReservation("RES-2005-1", 106L, "USB Cable", new BigDecimal("10.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res1);

        // Customer expected items 106 and 107, but checkout only requests 106
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(106L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("30.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(106L, 1, new BigDecimal("10.00")),
                        new ExpectedOrderItemRequest(107L, 1, new BigDecimal("20.00"))
                )
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getChangedItems()).hasSize(1);
                    PricingItemDiff diff = pce.getChangedItems().get(0);
                    assertThat(diff.productId()).isEqualTo(107L);
                    assertThat(diff.changeType()).isEqualTo("ITEM_MISSING");
                });
    }

    @Test
    @DisplayName("6. Unexpected item in requested items -> Throws PricingConflictException with ITEM_UNEXPECTED")
    void testPricing_UnexpectedItem_ThrowsConflict() {
        Long userId = 2006L;
        String email = "buyer2006@shopverse.com";
        String idempotencyKey = "price-test-idem-2006";

        ReservationResponse res1 = mockReservation("RES-2006-1", 108L, "Product 108", new BigDecimal("10.00"), 1);
        ReservationResponse res2 = mockReservation("RES-2006-2", 109L, "Product 109", new BigDecimal("20.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenReturn(res2);

        // Customer reviewed only 108, but checkout request includes 108 and 109
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(108L, 1), new OrderItemRequest(109L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("10.00"), "USD",
                List.of(new ExpectedOrderItemRequest(108L, 1, new BigDecimal("10.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getChangedItems()).hasSize(1);
                    PricingItemDiff diff = pce.getChangedItems().get(0);
                    assertThat(diff.productId()).isEqualTo(109L);
                    assertThat(diff.changeType()).isEqualTo("ITEM_UNEXPECTED");
                });
    }

    @Test
    @DisplayName("7. Quantity mismatch between expected and requested -> Throws PricingConflictException with QUANTITY_MISMATCH")
    void testPricing_QuantityMismatch_ThrowsConflict() {
        Long userId = 2007L;
        String email = "buyer2007@shopverse.com";
        String idempotencyKey = "price-test-idem-2007";

        ReservationResponse res1 = mockReservation("RES-2007-1", 110L, "Desk Lamp", new BigDecimal("25.00"), 2);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res1);

        // Reviewed quantity 1, but requested quantity 2
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(110L, 2)),
                "100 Main St", "100 Main St",
                new BigDecimal("25.00"), "USD",
                List.of(new ExpectedOrderItemRequest(110L, 1, new BigDecimal("25.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getChangedItems()).hasSize(1);
                    PricingItemDiff diff = pce.getChangedItems().get(0);
                    assertThat(diff.productId()).isEqualTo(110L);
                    assertThat(diff.changeType()).isEqualTo("QUANTITY_MISMATCH");
                    assertThat(diff.requestedQuantity()).isEqualTo(2);
                    assertThat(diff.expectedQuantity()).isEqualTo(1);
                });
    }

    @Test
    @DisplayName("8. Currency mismatch (EUR vs USD) -> Throws PricingConflictException with CURRENCY_MISMATCH")
    void testPricing_CurrencyMismatch_ThrowsConflict() {
        Long userId = 2008L;
        String email = "buyer2008@shopverse.com";
        String idempotencyKey = "price-test-idem-2008";

        ReservationResponse res1 = mockReservation("RES-2008-1", 111L, "Chair", new BigDecimal("150.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res1);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(111L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("150.00"), "EUR",
                List.of(new ExpectedOrderItemRequest(111L, 1, new BigDecimal("150.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class)
                .satisfies(ex -> {
                    PricingConflictException pce = (PricingConflictException) ex;
                    assertThat(pce.getErrorCode()).isEqualTo("CURRENCY_MISMATCH");
                    assertThat(pce.getCurrency()).isEqualTo("EUR");
                });

        verify(inventoryClient, times(1)).release(eq("RES-2008-1"), anyString());
    }

    @Test
    @DisplayName("9. Scale differences (100.00 vs 100.0) -> Evaluated as equal, order created successfully")
    void testPricing_ScaleDifferences_TreatedAsEqual() {
        Long userId = 2009L;
        String email = "buyer2009@shopverse.com";
        String idempotencyKey = "price-test-idem-2009";

        ReservationResponse res = mockReservation("RES-2009", 112L, "Monitor", new BigDecimal("100.0"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        mockPaymentSuccess(new BigDecimal("100.00"));

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(112L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(112L, 1, new BigDecimal("100.00")))
        );

        OrderResponse response = orderService.createOrder(userId, email, idempotencyKey, request);

        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(response.totalAmount()).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("10. Duplicate expected product IDs -> Rejected with IllegalArgumentException")
    void testPricing_DuplicateExpectedProductIds_Rejected() {
        assertThatThrownBy(() -> new CreateOrderRequest(
                List.of(new OrderItemRequest(113L, 2)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(113L, 1, new BigDecimal("50.00")),
                        new ExpectedOrderItemRequest(113L, 1, new BigDecimal("50.00"))
                )
        )).isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Duplicate product ID in expected items: 113");
    }

    @Test
    @DisplayName("11. Partial reservation followed by price conflict -> All acquired reservations released")
    void testPricing_PartialReservationPriceConflict_AllReleased() {
        Long userId = 2011L;
        String email = "buyer2011@shopverse.com";
        String idempotencyKey = "price-test-idem-2011";

        ReservationResponse res1 = mockReservation("RES-2011-1", 114L, "Item 1", new BigDecimal("50.00"), 1);
        ReservationResponse res2 = mockReservation("RES-2011-2", 115L, "Item 2", new BigDecimal("60.00"), 1); // was 50
        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenReturn(res2);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(114L, 1), new OrderItemRequest(115L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(114L, 1, new BigDecimal("50.00")),
                        new ExpectedOrderItemRequest(115L, 1, new BigDecimal("50.00"))
                )
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class);

        verify(inventoryClient, times(1)).release(eq("RES-2011-1"), anyString());
        verify(inventoryClient, times(1)).release(eq("RES-2011-2"), anyString());
    }

    @Test
    @DisplayName("12. Stock reservation failure -> Standard InventoryAllocationException preserved, pricing validation not run")
    void testPricing_StockReservationFailure_ThrowsInventoryAllocationException() {
        Long userId = 2012L;
        String email = "buyer2012@shopverse.com";
        String idempotencyKey = "price-test-idem-2012";

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenThrow(new InventoryAllocationException(116L, "Insufficient stock for product 116"));

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(116L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(116L, 1, new BigDecimal("50.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(InventoryAllocationException.class);
    }

    @Test
    @DisplayName("13. Compensation failure during pricing conflict -> Saga transitions to COMPENSATION_FAILED, 409 still propagates")
    void testPricing_CompensationFailure_SagaStateCompensationFailed() {
        Long userId = 2013L;
        String email = "buyer2013@shopverse.com";
        String idempotencyKey = "price-test-idem-2013";

        ReservationResponse res = mockReservation("RES-2013", 117L, "Item 117", new BigDecimal("75.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        doThrow(new RuntimeException("Product Service connection timeout during release"))
                .when(inventoryClient).release(anyString(), anyString());

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(117L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(117L, 1, new BigDecimal("50.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class);

        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.COMPENSATION_FAILED);
    }

    @Test
    @DisplayName("14. Same idempotency key replay -> Existing order returned without duplication")
    void testPricing_IdempotentReplay_ReturnsExistingOrder() {
        Long userId = 2014L;
        String email = "buyer2014@shopverse.com";
        String idempotencyKey = "price-test-idem-2014";

        ReservationResponse res = mockReservation("RES-2014", 118L, "Tablet", new BigDecimal("200.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        mockPaymentSuccess(new BigDecimal("200.00"));

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(118L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("200.00"), "USD",
                List.of(new ExpectedOrderItemRequest(118L, 1, new BigDecimal("200.00")))
        );

        OrderResponse res1 = orderService.createOrder(userId, email, idempotencyKey, request);
        OrderResponse res2 = orderService.createOrder(userId, email, idempotencyKey, request);

        assertThat(res1.orderNumber()).isEqualTo(res2.orderNumber());
        verify(paymentClient, times(1)).processPayment(anyString(), any(), any());
    }

    @Test
    @DisplayName("15. New idempotency key with newly reviewed snapshot -> New order created at new price")
    void testPricing_NewKeyWithNewlyReviewedSnapshot_CreatesNewOrder() {
        Long userId = 2015L;
        String email = "buyer2015@shopverse.com";

        ReservationResponse res = mockReservation("RES-2015", 119L, "Speaker", new BigDecimal("80.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        mockPaymentSuccess(new BigDecimal("80.00"));

        // Step 1: Attempt at old price ($70) -> Fails with PricingConflictException
        CreateOrderRequest oldRequest = new CreateOrderRequest(
                List.of(new OrderItemRequest(119L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("70.00"), "USD",
                List.of(new ExpectedOrderItemRequest(119L, 1, new BigDecimal("70.00")))
        );
        assertThatThrownBy(() -> orderService.createOrder(userId, email, "price-test-idem-2015-old", oldRequest))
                .isInstanceOf(PricingConflictException.class);

        // Step 2: Customer re-reviews at $80, submits with new idempotency key -> Succeeds
        CreateOrderRequest newRequest = new CreateOrderRequest(
                List.of(new OrderItemRequest(119L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("80.00"), "USD",
                List.of(new ExpectedOrderItemRequest(119L, 1, new BigDecimal("80.00")))
        );
        OrderResponse response = orderService.createOrder(userId, email, "price-test-idem-2015-new", newRequest);

        assertThat(response).isNotNull();
        assertThat(response.totalAmount()).isEqualByComparingTo(new BigDecimal("80.00"));
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    @DisplayName("16. Scale-insensitivity in fingerprint: 100.00 and 100.0 yield identical fingerprint")
    void testPricing_Fingerprint_ScaleInsensitive() {
        CreateOrderRequest req1 = new CreateOrderRequest(
                List.of(new OrderItemRequest(1L, 2)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(1L, 2, new BigDecimal("50.00")))
        );

        CreateOrderRequest req2 = new CreateOrderRequest(
                List.of(new OrderItemRequest(1L, 2)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.0"), "usd",
                List.of(new ExpectedOrderItemRequest(1L, 2, new BigDecimal("50.0")))
        );

        String fp1 = RequestFingerprintUtil.calculateFingerprint(req1);
        String fp2 = RequestFingerprintUtil.calculateFingerprint(req2);

        assertThat(fp1).isEqualTo(fp2);
    }

    @Test
    @DisplayName("17. Currency mismatch (EUR vs store USD) triggers PricingConflictException, compensates reservations, and leaves no persisted order")
    void testPricing_CurrencyMismatch_EUR_RejectedWithCompensation() {
        Long userId = 2017L;
        String email = "buyer2017@shopverse.com";
        String idempotencyKey = "price-test-idem-2017";

        ReservationResponse res = mockReservation("RES-2017", 120L, "Gadget", new BigDecimal("50.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(120L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("50.00"), "EUR",
                List.of(new ExpectedOrderItemRequest(120L, 1, new BigDecimal("50.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOfSatisfying(PricingConflictException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo("CURRENCY_MISMATCH");
                    assertThat(ex.getCurrency()).isEqualTo("EUR");
                });

        // Verify reservation was released during compensation
        verify(inventoryClient, times(1)).release(eq("RES-2017"), anyString());

        // Verify order was never saved
        assertThat(orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)).isEmpty();

        // Verify saga state is FAILED
        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.FAILED);
    }

    @Test
    @DisplayName("18. Lowercase currency ('usd') matches store currency ('USD') without conflict")
    void testPricing_CurrencyCaseInsensitive_USD() {
        Long userId = 2018L;
        String email = "buyer2018@shopverse.com";
        String idempotencyKey = "price-test-idem-2018";

        ReservationResponse res = mockReservation("RES-2018", 121L, "Widget", new BigDecimal("45.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        mockPaymentSuccess(new BigDecimal("45.00"));

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(121L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("45.00"), "usd",
                List.of(new ExpectedOrderItemRequest(121L, 1, new BigDecimal("45.00")))
        );

        OrderResponse response = orderService.createOrder(userId, email, idempotencyKey, request);
        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    @DisplayName("19. Saga state FAILED is durable in database via REQUIRES_NEW and not rolled back by PricingConflictException")
    void testPricing_SagaStateDurableOnConflict() {
        Long userId = 2019L;
        String email = "buyer2019@shopverse.com";
        String idempotencyKey = "price-test-idem-2019";

        ReservationResponse res = mockReservation("RES-2019", 122L, "Headphones", new BigDecimal("120.00"), 1);
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(122L, 1)),
                "100 Main St", "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(122L, 1, new BigDecimal("100.00")))
        );

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(PricingConflictException.class);

        // Verify saga was committed and persisted with FAILED state despite the exception escaping createOrder
        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.FAILED);
        assertThat(saga.getLastError()).contains("Checkout price conflict detected");
    }
}
