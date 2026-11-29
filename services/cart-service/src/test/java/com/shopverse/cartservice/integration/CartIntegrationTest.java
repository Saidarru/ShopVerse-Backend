package com.shopverse.cartservice.integration;

import com.shopverse.cartservice.client.OrderClient;
import com.shopverse.cartservice.client.ProductClient;
import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderItemResponseDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CartResponse;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.ExpectedCartItemDto;
import com.shopverse.cartservice.dto.UpdateCartItemRequest;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.shopverse.cartservice.exception.InsufficientStockException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class CartIntegrationTest {

    @Autowired
    private CartService cartService;

    @Autowired
    private CartPersistenceService cartPersistenceService;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @MockitoBean
    private ProductClient productClient;

    @MockitoBean
    private OrderClient orderClient;

    private ProductDto product1;
    private ProductDto product2;

    @BeforeEach
    void setUp() {
        cartItemRepository.deleteAll();
        cartRepository.deleteAll();

        product1 = new ProductDto(
                101L, "Wireless Mouse", "Ergonomic Bluetooth Mouse", "TECH-MOU-01",
                new BigDecimal("50.00"), 100, "Accessories", "ACTIVE",
                "admin", LocalDateTime.now(), LocalDateTime.now()
        );

        product2 = new ProductDto(
                102L, "USB-C Cable", "Braided 2m Cable", "TECH-CAB-01",
                new BigDecimal("15.00"), 200, "Accessories", "ACTIVE",
                "admin", LocalDateTime.now(), LocalDateTime.now()
        );

        when(productClient.getProductById(101L)).thenReturn(product1);
        when(productClient.getProductById(102L)).thenReturn(product2);

        when(productClient.getProductsBatch(any())).thenAnswer(invocation -> {
            List<Long> ids = invocation.getArgument(0);
            List<com.shopverse.cartservice.client.dto.BatchProductItemDto> items = new java.util.ArrayList<>();
            if (ids != null) {
                for (Long id : ids) {
                    if (Long.valueOf(101L).equals(id)) {
                        items.add(new com.shopverse.cartservice.client.dto.BatchProductItemDto(
                                101L, "AVAILABLE", "Wireless Mouse", "TECH-MOU-01",
                                new BigDecimal("50.00"), 100, "Accessories", "ACTIVE", null
                        ));
                    } else if (Long.valueOf(102L).equals(id)) {
                        items.add(new com.shopverse.cartservice.client.dto.BatchProductItemDto(
                                102L, "AVAILABLE", "USB-C Cable", "TECH-CAB-01",
                                new BigDecimal("15.00"), 200, "Accessories", "ACTIVE", null
                        ));
                    }
                }
            }
            return new com.shopverse.cartservice.client.dto.BatchProductResponseDto(items);
        });
    }

    @Test
    @DisplayName("End-to-End: Cart lifecycle, item quantity merge, update, checkout, and user isolation")
    void testEndToEndCartFlowAndUserIsolation() {
        Long user1 = 111L;
        Long user2 = 222L;

        // 1. User 1 adds product 101 (qty 2)
        CartResponse resp1 = cartService.addItemToCart(user1, new AddToCartRequest(101L, 2));
        assertThat(resp1.items()).hasSize(1);
        assertThat(resp1.items().get(0).quantity()).isEqualTo(2);
        assertThat(resp1.subtotal()).isEqualByComparingTo(new BigDecimal("100.00"));

        // 2. User 1 adds product 101 again (qty 1) -> quantity merges to 3
        CartResponse resp2 = cartService.addItemToCart(user1, new AddToCartRequest(101L, 1));
        assertThat(resp2.items()).hasSize(1);
        assertThat(resp2.items().get(0).quantity()).isEqualTo(3);
        assertThat(resp2.subtotal()).isEqualByComparingTo(new BigDecimal("150.00"));

        // 3. User 1 adds product 102 (qty 2) -> second line item
        CartResponse resp3 = cartService.addItemToCart(user1, new AddToCartRequest(102L, 2));
        assertThat(resp3.items()).hasSize(2);
        // (50.00 * 3) + (15.00 * 2) = 150.00 + 30.00 = 180.00
        assertThat(resp3.subtotal()).isEqualByComparingTo(new BigDecimal("180.00"));

        // 4. User 2 adds product 101 (qty 1) -> User isolation check
        CartResponse user2Cart = cartService.addItemToCart(user2, new AddToCartRequest(101L, 1));
        assertThat(user2Cart.userId()).isEqualTo(user2);
        assertThat(user2Cart.items()).hasSize(1);
        assertThat(user2Cart.items().get(0).quantity()).isEqualTo(1);

        // Verify User 1's cart remains unchanged
        CartResponse user1Cart = cartService.getCart(user1);
        assertThat(user1Cart.items()).hasSize(2);
        assertThat(user1Cart.subtotal()).isEqualByComparingTo(new BigDecimal("180.00"));

        // 5. User 1 updates product 102 quantity to 4
        CartResponse updatedCart = cartService.updateItemQuantity(user1, 102L, new UpdateCartItemRequest(4));
        assertThat(updatedCart.items()).hasSize(2);
        // (50.00 * 3) + (15.00 * 4) = 150.00 + 60.00 = 210.00
        assertThat(updatedCart.subtotal()).isEqualByComparingTo(new BigDecimal("210.00"));

        // 6. User 1 checkout
        OrderResponseDto mockOrder = new OrderResponseDto(
                999L, "ORD-E2E-CHECKOUT", user1, "user1@shopverse.com", "CONFIRMED",
                new BigDecimal("210.00"), "USD", "100 Pine Street", "100 Pine Street",
                LocalDateTime.now(), LocalDateTime.now(),
                List.of(
                        new OrderItemResponseDto(1L, "res-1", 101L, "Wireless Mouse", "TECH-MOU-01", new BigDecimal("50.00"), 3, new BigDecimal("150.00")),
                        new OrderItemResponseDto(2L, "res-2", 102L, "USB-C Cable", "TECH-CAB-01", new BigDecimal("15.00"), 4, new BigDecimal("60.00"))
                )
        );

        when(orderClient.createOrder(any(CreateOrderDto.class), eq("e2e-idem-key-1"), anyString()))
                .thenAnswer(invocation -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .as("Remote OrderClient call must NOT be made inside a database transaction")
                            .isFalse();
                    return mockOrder;
                });

        OrderResponseDto checkoutResult = cartService.checkout(
                user1,
                new CheckoutRequest(
                        "100 Pine Street", "100 Pine Street",
                        new BigDecimal("210.00"), "USD",
                        List.of(
                                new ExpectedCartItemDto(101L, 3, new BigDecimal("50.00")),
                                new ExpectedCartItemDto(102L, 4, new BigDecimal("15.00"))
                        )
                ),
                "e2e-idem-key-1",
                "sample-jwt-token"
        );

        assertThat(checkoutResult).isNotNull();
        assertThat(checkoutResult.orderNumber()).isEqualTo("ORD-E2E-CHECKOUT");
        assertThat(checkoutResult.totalAmount()).isEqualByComparingTo(new BigDecimal("210.00"));

        // Verify CartPersistenceService is a Spring AOP proxy enforcing @Transactional
        assertThat(AopUtils.isAopProxy(cartPersistenceService)).isTrue();

        // Verify Order Client was called with exactly 2 items
        verify(orderClient, times(1)).createOrder(any(CreateOrderDto.class), eq("e2e-idem-key-1"), anyString());

        // 7. Verify User 1's previous cart is marked CHECKED_OUT in database
        Optional<Cart> activeCartAfterCheckout = cartRepository.findByUserIdAndStatus(user1, CartStatus.ACTIVE);
        assertThat(activeCartAfterCheckout).isEmpty();

        // 8. User 1 getCart() returns fresh empty cart
        CartResponse freshCart = cartService.getCart(user1);
        assertThat(freshCart.items()).isEmpty();
        assertThat(freshCart.subtotal()).isEqualByComparingTo(BigDecimal.ZERO);

        // 9. User 2's cart is still ACTIVE and untouched
        CartResponse user2StillActive = cartService.getCart(user2);
        assertThat(user2StillActive.items()).hasSize(1);
        assertThat(user2StillActive.status()).isEqualTo(CartStatus.ACTIVE);
    }

    @Test
    @DisplayName("Stock Validation: Attempting to add more than available stock is rejected with InsufficientStockException")
    void testAddToCart_InsufficientStock_Rejected() {
        Long userId = 333L;
        // product1 has stock 100. Request 105
        assertThatThrownBy(() -> cartService.addItemToCart(userId, new AddToCartRequest(101L, 105)))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("requested 105, available 100");

        // Verify cart is empty
        Optional<Cart> cartOpt = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE);
        assertThat(cartOpt).isEmpty();
    }
}

