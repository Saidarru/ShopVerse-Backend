package com.shopverse.cartservice.integration;

import com.shopverse.cartservice.client.OrderClient;
import com.shopverse.cartservice.client.ProductClient;
import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.ExpectedCartItemDto;
import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.repository.CartItemRepository;
import com.shopverse.cartservice.repository.CartRepository;
import com.shopverse.cartservice.service.CartPersistenceService;
import com.shopverse.cartservice.service.CartService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class CartTransactionBoundaryIntegrationTest {

    @Autowired
    private CartService cartService;

    @MockitoSpyBean
    private CartPersistenceService cartPersistenceService;

    @MockitoSpyBean
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @MockitoBean
    private ProductClient productClient;

    @MockitoBean
    private OrderClient orderClient;

    private ProductDto testProduct;

    @BeforeEach
    void setUp() {
        cartItemRepository.deleteAll();
        cartRepository.deleteAll();

        testProduct = new ProductDto(
                101L, "Wireless Mouse", "Ergonomic Bluetooth Mouse", "TECH-MOU-01",
                new BigDecimal("50.00"), 100, "Accessories", "ACTIVE",
                "admin", LocalDateTime.now(), LocalDateTime.now()
        );

        when(productClient.getProductById(101L)).thenReturn(testProduct);

        when(productClient.getProductsBatch(any())).thenAnswer(invocation -> {
            List<Long> ids = invocation.getArgument(0);
            List<com.shopverse.cartservice.client.dto.BatchProductItemDto> items = new java.util.ArrayList<>();
            if (ids != null) {
                for (Long id : ids) {
                    items.add(new com.shopverse.cartservice.client.dto.BatchProductItemDto(
                            id, "AVAILABLE", "Wireless Mouse", "TECH-MOU-01",
                            new BigDecimal("50.00"), 100, "Accessories", "ACTIVE", null
                    ));
                }
            }
            return new com.shopverse.cartservice.client.dto.BatchProductResponseDto(items);
        });
    }

    @Test
    @DisplayName("Verification: CartPersistenceService is a Spring AOP proxy enforcing @Transactional")
    void testCartPersistenceService_IsSpringAopProxy() {
        assertThat(AopUtils.isAopProxy(cartPersistenceService))
                .as("CartPersistenceService must be a Spring AOP proxy to enforce @Transactional boundary")
                .isTrue();
    }

    @Test
    @DisplayName("Verification: Remote OrderClient call is strictly executed outside any local database transaction")
    void testCheckout_RemoteOrderClientCallIsNotInsideDatabaseTransaction() {
        Long userId = 501L;
        cartService.addItemToCart(userId, new AddToCartRequest(101L, 2));

        when(orderClient.createOrder(any(CreateOrderDto.class), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    boolean txActive = TransactionSynchronizationManager.isActualTransactionActive();
                    assertThat(txActive)
                            .as("Transaction must NOT be active during remote Order Service call")
                            .isFalse();
                    return new OrderResponseDto(
                            1L, "ORD-TX-001", userId, "user@test.com", "CONFIRMED",
                            new BigDecimal("100.00"), "USD", "Addr", "Addr",
                            LocalDateTime.now(), LocalDateTime.now(), List.of()
                    );
                });

        OrderResponseDto response = cartService.checkout(
                userId,
                new CheckoutRequest(
                        "Addr", "Addr",
                        new BigDecimal("100.00"), "USD",
                        List.of(new ExpectedCartItemDto(101L, 2, new BigDecimal("50.00")))
                ),
                "idem-tx-1", "mock-jwt"
        );

        assertThat(response).isNotNull();
        assertThat(response.orderNumber()).isEqualTo("ORD-TX-001");
    }

    @Test
    @DisplayName("Verification: Local cart changes roll back when a database failure occurs during cart persistence")
    void testMarkCartCheckedOut_RollsBackOnDatabaseFailure() {
        Long userId = 502L;

        // 1. Create a prior CHECKED_OUT cart
        Cart priorCheckedOutCart = Cart.create(userId);
        priorCheckedOutCart.setStatus(CartStatus.CHECKED_OUT);
        priorCheckedOutCart = cartRepository.save(priorCheckedOutCart);
        Long priorCartId = priorCheckedOutCart.getId();

        // 2. Create an active cart
        Cart activeCart = Cart.create(userId);
        activeCart = cartRepository.save(activeCart);
        Long activeCartId = activeCart.getId();

        // 3. Spy cartRepository to simulate a database failure on save when transitioning the active cart
        doThrow(new DataIntegrityViolationException("Simulated SQL Server constraint violation"))
                .when(cartRepository).save(argThat(cart -> cart != null && cart.getId() != null && cart.getId().equals(activeCartId)));

        // 4. Attempt markCartCheckedOut - must fail with the database exception
        assertThatThrownBy(() -> cartPersistenceService.markCartCheckedOut(activeCartId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Simulated SQL Server constraint violation");

        // 5. Verify transaction rollback:
        // - The prior checked-out cart deletion must be ROLLED BACK (still exists in DB)
        // - The active cart status must remain ACTIVE (not CHECKED_OUT)
        Optional<Cart> rolledBackPriorCart = cartRepository.findById(priorCartId);
        assertThat(rolledBackPriorCart).isPresent();
        assertThat(rolledBackPriorCart.get().getStatus()).isEqualTo(CartStatus.CHECKED_OUT);

        Optional<Cart> rolledBackActiveCart = cartRepository.findById(activeCartId);
        assertThat(rolledBackActiveCart).isPresent();
        assertThat(rolledBackActiveCart.get().getStatus()).isEqualTo(CartStatus.ACTIVE);
    }

    @Test
    @DisplayName("Failure Scenario & Idempotency: When cart persistence fails after order creation, client retrying with same Idempotency-Key safely succeeds without duplicate orders")
    void testCheckout_FailureDuringCartPersistenceAllowsSafeIdempotentRetry() {
        Long userId = 503L;
        String idempotencyKey = "retry-idempotency-key-" + UUID.randomUUID();

        // 1. Add item to cart
        cartService.addItemToCart(userId, new AddToCartRequest(101L, 2));
        Cart activeCart = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE).orElseThrow();
        Long cartId = activeCart.getId();

        OrderResponseDto existingOrder = new OrderResponseDto(
                888L, "ORD-RETRY-001", userId, "buyer@shopverse.com", "CONFIRMED",
                new BigDecimal("100.00"), "USD", "123 Street", "123 Street",
                LocalDateTime.now(), LocalDateTime.now(), List.of()
        );

        // Order service returns order for the given idempotency key
        when(orderClient.createOrder(any(CreateOrderDto.class), eq(idempotencyKey), anyString()))
                .thenReturn(existingOrder);

        // 2. Simulate transient failure on first markCartCheckedOut attempt during checkout
        doThrow(new DataIntegrityViolationException("Simulated transient DB lock conflict"))
                .doCallRealMethod()
                .when(cartPersistenceService).markCartCheckedOut(cartId);

        CheckoutRequest checkoutRequest = new CheckoutRequest(
                "123 Street", "123 Street",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedCartItemDto(101L, 2, new BigDecimal("50.00")))
        );

        // First attempt fails during cart update
        assertThatThrownBy(() -> cartService.checkout(userId, checkoutRequest, idempotencyKey, "jwt-token"))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Verify active cart was rolled back and is STILL ACTIVE
        Cart cartAfterFailedAttempt = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE).orElseThrow();
        assertThat(cartAfterFailedAttempt.getStatus()).isEqualTo(CartStatus.ACTIVE);
        assertThat(cartAfterFailedAttempt.getItems()).hasSize(1);

        // 3. Client retries checkout with the EXACT SAME Idempotency-Key
        OrderResponseDto retryResponse = cartService.checkout(userId, checkoutRequest, idempotencyKey, "jwt-token");

        // Verify retry succeeds and returns the order
        assertThat(retryResponse).isNotNull();
        assertThat(retryResponse.orderNumber()).isEqualTo("ORD-RETRY-001");

        // Verify OrderClient was called with the SAME idempotency key both times
        verify(orderClient, times(2)).createOrder(any(CreateOrderDto.class), eq(idempotencyKey), anyString());

        // Verify the active cart has now successfully transitioned to CHECKED_OUT
        Optional<Cart> activeCartAfterSuccess = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE);
        assertThat(activeCartAfterSuccess).isEmpty();

        Cart checkedOutCart = cartRepository.findById(cartId).orElseThrow();
        assertThat(checkedOutCart.getStatus()).isEqualTo(CartStatus.CHECKED_OUT);
    }
}

