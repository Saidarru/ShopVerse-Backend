package com.shopverse.cartservice.service;

import com.shopverse.cartservice.client.OrderClient;
import com.shopverse.cartservice.client.ProductClient;
import com.shopverse.cartservice.client.dto.BatchProductItemDto;
import com.shopverse.cartservice.client.dto.BatchProductResponseDto;
import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderItemResponseDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CartItemResponse;
import com.shopverse.cartservice.dto.CartResponse;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.ExpectedCartItemDto;
import com.shopverse.cartservice.dto.UpdateCartItemRequest;
import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartItem;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.exception.CartItemNotFoundException;
import com.shopverse.cartservice.exception.CartUnavailableItemsException;
import com.shopverse.cartservice.exception.EmptyCartException;
import com.shopverse.cartservice.exception.InsufficientStockException;
import com.shopverse.cartservice.exception.OrderServiceException;
import com.shopverse.cartservice.exception.ProductInactiveException;
import com.shopverse.cartservice.exception.ProductNotFoundException;
import com.shopverse.cartservice.repository.CartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductClient productClient;

    @Mock
    private OrderClient orderClient;

    private CartServiceImpl cartService;

    private ProductDto activeProduct;
    private ProductDto inactiveProduct;

    @BeforeEach
    void setUp() {
        cartService = new CartServiceImpl(cartRepository, productClient, orderClient);

        activeProduct = new ProductDto(
                1L, "Mechanical Keyboard", "RGB Gaming Keyboard", "TECH-KEY-001",
                new BigDecimal("100.00"), 50, "Electronics", "ACTIVE",
                "admin", LocalDateTime.now(), LocalDateTime.now()
        );

        inactiveProduct = new ProductDto(
                2L, "Discontinued Item", "Old stock", "TECH-OLD-001",
                new BigDecimal("20.00"), 0, "Electronics", "INACTIVE",
                "admin", LocalDateTime.now(), LocalDateTime.now()
        );

        lenient().when(productClient.getProductsBatch(any())).thenAnswer(invocation -> {
            List<Long> ids = invocation.getArgument(0);
            List<BatchProductItemDto> items = new java.util.ArrayList<>();
            if (ids != null) {
                for (Long id : ids) {
                    if (Long.valueOf(1L).equals(id)) {
                        items.add(new BatchProductItemDto(
                                1L, "AVAILABLE", "Mechanical Keyboard", "TECH-KEY-001",
                                new BigDecimal("100.00"), 50, "Electronics", "ACTIVE", null
                        ));
                    } else if (Long.valueOf(2L).equals(id)) {
                        items.add(new BatchProductItemDto(
                                2L, "INACTIVE", "Discontinued Item", "TECH-OLD-001",
                                new BigDecimal("20.00"), 0, "Electronics", "INACTIVE", "Product is inactive"
                        ));
                    }
                }
            }
            return new BatchProductResponseDto(items);
        });
    }

    @Test
    @DisplayName("Add Item: Creates new active cart and adds product with live pricing")
    void testAddItem_NewCart() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 2);

        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.empty());

        Cart newCart = Cart.create(userId);
        newCart.setId(101L);
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.addItemToCart(userId, request);

        assertThat(response).isNotNull();
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).productId()).isEqualTo(1L);
        assertThat(response.items().get(0).quantity()).isEqualTo(2);
        assertThat(response.items().get(0).lineTotal()).isEqualByComparingTo(new BigDecimal("200.00"));
        assertThat(response.subtotal()).isEqualByComparingTo(new BigDecimal("200.00"));
    }

    @Test
    @DisplayName("Add Item: Adding same product again increments quantity instead of creating duplicate row")
    void testAddItem_ExistingProductIncrementsQuantity() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 3);

        Cart existingCart = Cart.create(userId);
        existingCart.setId(101L);
        CartItem existingItem = CartItem.create(existingCart, 1L, 2);
        existingCart.addItem(existingItem);

        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(existingCart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.addItemToCart(userId, request);

        assertThat(response).isNotNull();
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).quantity()).isEqualTo(5); // 2 + 3 = 5
        assertThat(response.subtotal()).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    @DisplayName("Add Item: Inactive product throws ProductInactiveException")
    void testAddItem_InactiveProductRejected() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(2L, 1);

        when(productClient.getProductById(2L)).thenReturn(inactiveProduct);

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(ProductInactiveException.class)
                .hasMessageContaining("inactive or unavailable");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Non-existent product propagates ProductNotFoundException")
    void testAddItem_NonExistentProduct() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(999L, 1);

        when(productClient.getProductById(999L)).thenThrow(new ProductNotFoundException(999L));

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(ProductNotFoundException.class)
                .hasMessageContaining("999");
    }

    @Test
    @DisplayName("Add Item: Zero stock product rejected with InsufficientStockException")
    void testAddItem_ZeroStockProduct_ThrowsInsufficientStockException() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(3L, 1);
        ProductDto outOfStockProduct = new ProductDto(
                3L, "Out of Stock Product", "Zero inventory", "TECH-ZERO-001",
                new BigDecimal("50.00"), 0, "Electronics", "ACTIVE",
                "admin", LocalDateTime.now(), LocalDateTime.now()
        );

        when(productClient.getProductById(3L)).thenReturn(outOfStockProduct);

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("requested 1, available 0");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Requested quantity exceeds available stock rejected with InsufficientStockException")
    void testAddItem_RequestedExceedsStock_ThrowsInsufficientStockException() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 60); // stock is 50

        when(productClient.getProductById(1L)).thenReturn(activeProduct);

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("requested 60, available 50");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Existing cart item plus requested quantity exceeds stock rejected with InsufficientStockException")
    void testAddItem_ExistingCartItemPlusAddExceedsStock_ThrowsInsufficientStockException() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 10); // currently has 45, stock is 50, total 55 > 50

        Cart existingCart = Cart.create(userId);
        existingCart.setId(101L);
        CartItem existingItem = CartItem.create(existingCart, 1L, 45);
        existingCart.addItem(existingItem);

        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(existingCart));

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("requested 55, available 50");

        assertThat(existingItem.getQuantity()).isEqualTo(45);
        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Existing cart item plus requested quantity equals stock succeeds")
    void testAddItem_ExistingCartItemPlusAddEqualsStock_Success() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 5); // currently has 45, stock is 50, total 50 == 50

        Cart existingCart = Cart.create(userId);
        existingCart.setId(101L);
        CartItem existingItem = CartItem.create(existingCart, 1L, 45);
        existingCart.addItem(existingItem);

        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(existingCart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.addItemToCart(userId, request);

        assertThat(response).isNotNull();
        assertThat(existingItem.getQuantity()).isEqualTo(50);
        verify(cartRepository, times(1)).save(existingCart);
    }

    @Test
    @DisplayName("Update Quantity: Quantity exceeds stock rejected with InsufficientStockException")
    void testUpdateItemQuantity_ExceedsStock_ThrowsInsufficientStockException() {
        Long userId = 10L;
        UpdateCartItemRequest request = new UpdateCartItemRequest(55); // stock is 50

        when(productClient.getProductById(1L)).thenReturn(activeProduct);

        assertThatThrownBy(() -> cartService.updateItemQuantity(userId, 1L, request))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("requested 55, available 50");

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Product Service 503 propagates 503 Service Unavailable and never mutates cart")
    void testAddItem_ProductService503_Propagates503AndNeverMutatesCart() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 2);

        when(productClient.getProductById(1L))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Product Service is currently unavailable"));

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                });

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Product Service timeout propagates 503 Service Unavailable and never mutates cart")
    void testAddItem_ProductServiceTimeout_Propagates503AndNeverMutatesCart() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 2);

        when(productClient.getProductById(1L))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Product Service is temporarily unavailable"));

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                });

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Add Item: Open circuit breaker propagates 503 Service Unavailable and never mutates cart")
    void testAddItem_CircuitBreakerOpen_Propagates503AndNeverMutatesCart() {
        Long userId = 10L;
        AddToCartRequest request = new AddToCartRequest(1L, 2);

        when(productClient.getProductById(1L))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Product Service is currently unavailable. Please try again later."));

        assertThatThrownBy(() -> cartService.addItemToCart(userId, request))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                });

        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Update Quantity: Updates item quantity in active cart")
    void testUpdateItemQuantity_Success() {
        Long userId = 10L;
        UpdateCartItemRequest request = new UpdateCartItemRequest(4);

        Cart cart = Cart.create(userId);
        CartItem item = CartItem.create(cart, 1L, 2);
        cart.addItem(item);

        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.updateItemQuantity(userId, 1L, request);

        assertThat(response.items().get(0).quantity()).isEqualTo(4);
        assertThat(response.subtotal()).isEqualByComparingTo(new BigDecimal("400.00"));
    }

    @Test
    @DisplayName("Remove Item: Removes item from cart")
    void testRemoveItem_Success() {
        Long userId = 10L;
        Cart cart = Cart.create(userId);
        CartItem item = CartItem.create(cart, 1L, 2);
        cart.addItem(item);

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.removeItemFromCart(userId, 1L);

        assertThat(response.items()).isEmpty();
        assertThat(response.subtotal()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Checkout: Empty cart is rejected with EmptyCartException")
    void testCheckout_EmptyCartRejected() {
        Long userId = 10L;
        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedCartItemDto(1L, 1, new BigDecimal("100.00")))
        );
        Cart emptyCart = Cart.create(userId);

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(emptyCart));

        assertThatThrownBy(() -> cartService.checkout(userId, request, "idem-1", "mock-jwt"))
                .isInstanceOf(EmptyCartException.class)
                .hasMessageContaining("empty");

        verify(orderClient, never()).createOrder(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("Checkout: Successful order creation marks cart as CHECKED_OUT")
    void testCheckout_Success() {
        Long userId = 10L;
        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("200.00"), "USD",
                List.of(new ExpectedCartItemDto(1L, 2, new BigDecimal("100.00")))
        );
        Cart cart = Cart.create(userId);
        cart.setId(50L);
        CartItem item = CartItem.create(cart, 1L, 2);
        cart.addItem(item);

        OrderResponseDto orderResponse = new OrderResponseDto(
                1L, "ORD-20261031-ABC", userId, "buyer@shopverse.com", "CONFIRMED",
                new BigDecimal("200.00"), "USD", "123 Main St", "123 Main St",
                LocalDateTime.now(), LocalDateTime.now(),
                List.of(new OrderItemResponseDto(1L, "res-1", 1L, "Mechanical Keyboard", "TECH-KEY-001", new BigDecimal("100.00"), 2, new BigDecimal("200.00")))
        );

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(cartRepository.findById(50L)).thenReturn(Optional.of(cart));
        when(orderClient.createOrder(any(CreateOrderDto.class), eq("idem-key-100"), eq("mock-jwt-token")))
                .thenReturn(orderResponse);

        OrderResponseDto result = cartService.checkout(userId, request, "idem-key-100", "mock-jwt-token");

        assertThat(result).isNotNull();
        assertThat(result.orderNumber()).isEqualTo("ORD-20261031-ABC");
        assertThat(cart.getStatus()).isEqualTo(CartStatus.CHECKED_OUT);
        verify(cartRepository, times(1)).save(cart);
    }

    @Test
    @DisplayName("Checkout: Failure leaves cart intact and does NOT mark checked out")
    void testCheckout_FailureLeavesCartIntact() {
        Long userId = 10L;
        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("200.00"), "USD",
                List.of(new ExpectedCartItemDto(1L, 2, new BigDecimal("100.00")))
        );
        Cart cart = Cart.create(userId);
        cart.setId(50L);
        CartItem item = CartItem.create(cart, 1L, 2);
        cart.addItem(item);

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(orderClient.createOrder(any(CreateOrderDto.class), anyString(), anyString()))
                .thenThrow(new OrderServiceException(HttpStatus.CONFLICT, "Insufficient inventory"));

        assertThatThrownBy(() -> cartService.checkout(userId, request, "idem-key-100", "mock-jwt-token"))
                .isInstanceOf(OrderServiceException.class)
                .hasMessageContaining("Insufficient inventory");

        // Assert cart remains ACTIVE with items intact
        assertThat(cart.getStatus()).isEqualTo(CartStatus.ACTIVE);
        assertThat(cart.getItems()).hasSize(1);
        verify(cartRepository, never()).save(any());
    }

    @Test
    @DisplayName("Checkout: Delegates cart status update to CartPersistenceService")
    void testCheckout_DelegatesToCartPersistenceService() {
        CartPersistenceService mockPersistence = org.mockito.Mockito.mock(CartPersistenceService.class);
        CartServiceImpl serviceWithMock = new CartServiceImpl(cartRepository, productClient, orderClient, mockPersistence);

        Long userId = 10L;
        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedCartItemDto(1L, 1, new BigDecimal("100.00")))
        );
        Cart cart = Cart.create(userId);
        cart.setId(77L);
        cart.addItem(CartItem.create(cart, 1L, 1));

        OrderResponseDto orderResponse = new OrderResponseDto(
                1L, "ORD-20261031-XYZ", userId, "buyer@shopverse.com", "CONFIRMED",
                new BigDecimal("100.00"), "USD", "123 Main St", "123 Main St",
                LocalDateTime.now(), LocalDateTime.now(), List.of()
        );

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(orderClient.createOrder(any(CreateOrderDto.class), anyString(), anyString())).thenReturn(orderResponse);

        serviceWithMock.checkout(userId, request, "test-idem", "jwt");

        verify(mockPersistence, times(1)).markCartCheckedOut(77L);
    }

    @Test
    @DisplayName("Batch Lookup: Exactly one batch request for cart with multiple items")
    void testBuildCartResponse_ExactlyOneBatchCallForMultipleCartItems() {
        Long userId = 10L;
        Cart cart = Cart.create(userId);
        cart.setId(88L);
        cart.addItem(CartItem.create(cart, 1L, 2));
        cart.addItem(CartItem.create(cart, 2L, 1));

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));

        CartResponse response = cartService.getCart(userId);

        assertThat(response).isNotNull();
        assertThat(response.items()).hasSize(2);
        // Verify exactly one batch HTTP request was made with both product IDs
        verify(productClient, times(1)).getProductsBatch(List.of(1L, 2L));
        // Verify per-item getProductById was never called
        verify(productClient, never()).getProductById(anyLong());
    }

    @Test
    @DisplayName("Graceful Handling: Inactive product remains visible as UNAVAILABLE and excluded from total")
    void testBuildCartResponse_InactiveProductRemainsVisibleAsUnavailable() {
        Long userId = 10L;
        Cart cart = Cart.create(userId);
        cart.setId(89L);
        cart.addItem(CartItem.create(cart, 1L, 2)); // 2 x 100 = 200 (Active)
        cart.addItem(CartItem.create(cart, 2L, 3)); // 3 x 20 (Inactive)

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));

        CartResponse response = cartService.getCart(userId);

        assertThat(response.items()).hasSize(2);

        CartItemResponse activeItem = response.items().get(0);
        assertThat(activeItem.productId()).isEqualTo(1L);
        assertThat(activeItem.available()).isTrue();
        assertThat(activeItem.unavailableReason()).isNull();
        assertThat(activeItem.unitPrice()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(activeItem.lineTotal()).isEqualByComparingTo(new BigDecimal("200.00"));

        CartItemResponse inactiveItem = response.items().get(1);
        assertThat(inactiveItem.productId()).isEqualTo(2L);
        assertThat(inactiveItem.available()).isFalse();
        assertThat(inactiveItem.unavailableReason()).contains("inactive");
        // Unavailable items must have null price/lineTotal (never 0.00) to avoid implying the product is free
        assertThat(inactiveItem.unitPrice()).isNull();
        assertThat(inactiveItem.lineTotal()).isNull();

        // Monetary totals: Subtotal must strictly exclude unavailable items
        assertThat(response.subtotal()).isEqualByComparingTo(new BigDecimal("200.00"));
        assertThat(response.totalItems()).isEqualTo(2); // Only active item quantity
    }

    @Test
    @DisplayName("Graceful Handling: Deleted/Not-Found product remains visible as UNAVAILABLE without 404 error")
    void testBuildCartResponse_DeletedProductRemainsVisibleAsUnavailable() {
        Long userId = 10L;
        Cart cart = Cart.create(userId);
        cart.setId(90L);
        cart.addItem(CartItem.create(cart, 999L, 1)); // Product deleted from catalog

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(productClient.getProductsBatch(List.of(999L))).thenReturn(new BatchProductResponseDto(List.of(
                new BatchProductItemDto(999L, "NOT_FOUND", null, null, null, null, null, null, "Product with ID 999 does not exist in catalogue")
        )));

        CartResponse response = cartService.getCart(userId);

        assertThat(response.items()).hasSize(1);
        CartItemResponse deletedItem = response.items().get(0);
        assertThat(deletedItem.productId()).isEqualTo(999L);
        assertThat(deletedItem.available()).isFalse();
        assertThat(deletedItem.productName()).isNull();
        assertThat(deletedItem.unavailableReason()).contains("does not exist");
        // Unavailable items must have null price/lineTotal (never 0.00) to avoid implying the product is free
        assertThat(deletedItem.unitPrice()).isNull();
        assertThat(deletedItem.lineTotal()).isNull();
        assertThat(response.subtotal()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totalItems()).isEqualTo(0);
    }

    @Test
    @DisplayName("Checkout: Blocked with CartUnavailableItemsException when cart contains unavailable item")
    void testCheckout_BlockedWhenCartContainsUnavailableItems() {
        Long userId = 10L;
        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("120.00"), "USD",
                List.of(
                        new ExpectedCartItemDto(1L, 1, new BigDecimal("100.00")),
                        new ExpectedCartItemDto(2L, 1, new BigDecimal("20.00"))
                )
        );
        Cart cart = Cart.create(userId);
        cart.setId(91L);
        cart.addItem(CartItem.create(cart, 1L, 1)); // Active
        cart.addItem(CartItem.create(cart, 2L, 1)); // Inactive

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.checkout(userId, request, "test-idem", "jwt"))
                .isInstanceOf(CartUnavailableItemsException.class)
                .hasMessageContaining("2");

        // Cart remains ACTIVE in DB, order is never created
        assertThat(cart.getStatus()).isEqualTo(CartStatus.ACTIVE);
        verify(orderClient, never()).createOrder(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("Cart Modification: Customer can remove unavailable item from cart")
    void testRemoveItem_CanRemoveUnavailableItem() {
        Long userId = 10L;
        Cart cart = Cart.create(userId);
        cart.setId(92L);
        CartItem inactiveItem = CartItem.create(cart, 2L, 1);
        cart.addItem(inactiveItem);

        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CartResponse response = cartService.removeItemFromCart(userId, 2L);

        assertThat(response.items()).isEmpty();
        assertThat(response.subtotal()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(cartRepository, times(1)).save(cart);
    }

    @Test
    @DisplayName("Empty Cart: Returns empty CartResponse without calling Product Service batch endpoint")
    void testBuildCartResponse_EmptyCartReturnsEmptyResponseWithoutHttpCall() {
        Long userId = 10L;
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)).thenReturn(Optional.empty());

        CartResponse response = cartService.getCart(userId);

        assertThat(response.items()).isEmpty();
        assertThat(response.subtotal()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totalItems()).isEqualTo(0);
        verify(productClient, never()).getProductsBatch(any());
    }
}

