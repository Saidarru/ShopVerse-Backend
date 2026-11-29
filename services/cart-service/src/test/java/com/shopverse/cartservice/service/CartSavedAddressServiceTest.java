package com.shopverse.cartservice.service;

import com.shopverse.cartservice.client.OrderClient;
import com.shopverse.cartservice.client.ProductClient;
import com.shopverse.cartservice.client.dto.BatchProductItemDto;
import com.shopverse.cartservice.client.dto.BatchProductResponseDto;
import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderAddressSnapshotDto;
import com.shopverse.cartservice.client.dto.OrderItemResponseDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.ExpectedCartItemDto;
import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartItem;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.repository.CartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartSavedAddressServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductClient productClient;

    @Mock
    private OrderClient orderClient;

    private CartServiceImpl cartService;

    @BeforeEach
    void setUp() {
        cartService = new CartServiceImpl(cartRepository, productClient, orderClient);
    }

    private Cart sampleCart(Long userId) {
        Cart cart = Cart.create(userId);
        cart.setId(50L);
        CartItem item = CartItem.create(cart, 1L, 1);
        cart.addItem(item);
        return cart;
    }

    private BatchProductResponseDto availableBatch() {
        return new BatchProductResponseDto(List.of(
                new BatchProductItemDto(1L, "AVAILABLE", "Keyboard", "SKU-KB-1",
                        new BigDecimal("100.00"), 10, "Electronics", "ACTIVE", null)
        ));
    }

    @Test
    @DisplayName("checkout forwards saved shippingAddressId and billingAddressId cleanly without blank overwrite")
    void forwardsSavedAddressIdsCleanly() {
        Long userId = 42L;
        Cart cart = sampleCart(userId);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE))
                .thenReturn(Optional.of(cart));
        when(cartRepository.findById(50L)).thenReturn(Optional.of(cart));
        when(productClient.getProductsBatch(List.of(1L))).thenReturn(availableBatch());
        when(cartRepository.save(any(Cart.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderAddressSnapshotDto snap = new OrderAddressSnapshotDto(
                101L, "HOME", "Jane Doe", "+15550102000",
                "742 Evergreen Terrace", null, "Springfield", "OR", "97477", "US",
                "Jane Doe, 742 Evergreen Terrace, Springfield, OR 97477, US (+15550102000)"
        );
        OrderResponseDto orderResp = new OrderResponseDto(
                1L, "ORD-1", userId, "jane@shopverse.com", "CONFIRMED",
                new BigDecimal("100.00"), "USD", snap.formattedAddress(), snap.formattedAddress(),
                LocalDateTime.now(), LocalDateTime.now(),
                List.of(new OrderItemResponseDto(1L, "res-1", 1L, "Keyboard", "SKU-KB-1", new BigDecimal("100.00"), 1, new BigDecimal("100.00"))),
                null, null, 101L, 102L, snap, snap
        );
        when(orderClient.createOrder(any(CreateOrderDto.class), eq("idem-addr-cart-1"), eq("jwt-tok")))
                .thenReturn(orderResp);

        CheckoutRequest request = new CheckoutRequest(
                null,
                null,
                new BigDecimal("100.00"),
                "USD",
                List.of(new ExpectedCartItemDto(1L, 1, new BigDecimal("100.00"))),
                101L,
                102L
        );

        OrderResponseDto actual = cartService.checkout(userId, request, "idem-addr-cart-1", "jwt-tok");

        ArgumentCaptor<CreateOrderDto> captor = ArgumentCaptor.forClass(CreateOrderDto.class);
        verify(orderClient).createOrder(captor.capture(), eq("idem-addr-cart-1"), eq("jwt-tok"));

        CreateOrderDto forwarded = captor.getValue();
        assertThat(forwarded.shippingAddressId()).isEqualTo(101L);
        assertThat(forwarded.billingAddressId()).isEqualTo(102L);
        assertThat(forwarded.shippingAddress()).isNull();
        assertThat(forwarded.billingAddress()).isNull();
        assertThat(actual.shippingAddressId()).isEqualTo(101L);
        assertThat(actual.billingAddressId()).isEqualTo(102L);
    }

    @Test
    @DisplayName("checkout supports inline shippingAddress mixed with saved billingAddressId without copying shipping into billing")
    void supportsInlineShippingWithSavedBillingAddressId() {
        Long userId = 43L;
        Cart cart = sampleCart(userId);
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE))
                .thenReturn(Optional.of(cart));
        when(cartRepository.findById(50L)).thenReturn(Optional.of(cart));
        when(productClient.getProductsBatch(List.of(1L))).thenReturn(availableBatch());
        when(cartRepository.save(any(Cart.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderClient.createOrder(any(CreateOrderDto.class), eq("idem-mixed-1"), eq("jwt-tok"))).thenReturn(new OrderResponseDto(
                2L, "ORD-2", userId, "u@shopverse.com", "CONFIRMED",
                new BigDecimal("100.00"), "USD", "10 Inline Way", "Saved Bill",
                LocalDateTime.now(), LocalDateTime.now(), List.of()
        ));

        CheckoutRequest request = new CheckoutRequest(
                "10 Inline Way",
                null,
                new BigDecimal("100.00"),
                "USD",
                List.of(new ExpectedCartItemDto(1L, 1, new BigDecimal("100.00"))),
                null,
                205L
        );

        cartService.checkout(userId, request, "idem-mixed-1", "jwt-tok");

        ArgumentCaptor<CreateOrderDto> captor = ArgumentCaptor.forClass(CreateOrderDto.class);
        verify(orderClient).createOrder(captor.capture(), eq("idem-mixed-1"), eq("jwt-tok"));

        CreateOrderDto forwarded = captor.getValue();
        assertThat(forwarded.shippingAddress()).isEqualTo("10 Inline Way");
        assertThat(forwarded.shippingAddressId()).isNull();
        assertThat(forwarded.billingAddressId()).isEqualTo(205L);
        assertThat(forwarded.billingAddress()).isNull();
    }
}
