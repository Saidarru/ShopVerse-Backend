package com.shopverse.cartservice.service;

import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.exception.CartNotFoundException;
import com.shopverse.cartservice.repository.CartRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartPersistenceServiceTest {

    @Mock
    private CartRepository cartRepository;

    private CartPersistenceService cartPersistenceService;

    @BeforeEach
    void setUp() {
        cartPersistenceService = new CartPersistenceService(cartRepository);
    }

    @Test
    @DisplayName("markCartCheckedOut: Transitions cart to CHECKED_OUT and saves")
    void testMarkCartCheckedOut_Success() {
        Long cartId = 100L;
        Long userId = 42L;

        Cart cart = Cart.create(userId);
        cart.setId(cartId);

        when(cartRepository.findById(cartId)).thenReturn(Optional.of(cart));
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.CHECKED_OUT)).thenReturn(Optional.empty());

        cartPersistenceService.markCartCheckedOut(cartId);

        assertThat(cart.getStatus()).isEqualTo(CartStatus.CHECKED_OUT);
        verify(cartRepository, times(1)).save(cart);
        verify(cartRepository, times(1)).flush();
    }

    @Test
    @DisplayName("markCartCheckedOut: Deletes older checked-out cart to honor unique constraint before transitioning")
    void testMarkCartCheckedOut_DeletesPriorCheckedOutCart() {
        Long currentCartId = 200L;
        Long priorCartId = 100L;
        Long userId = 42L;

        Cart currentCart = Cart.create(userId);
        currentCart.setId(currentCartId);

        Cart priorCart = Cart.create(userId);
        priorCart.setId(priorCartId);
        priorCart.setStatus(CartStatus.CHECKED_OUT);

        when(cartRepository.findById(currentCartId)).thenReturn(Optional.of(currentCart));
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.CHECKED_OUT)).thenReturn(Optional.of(priorCart));

        cartPersistenceService.markCartCheckedOut(currentCartId);

        verify(cartRepository, times(1)).delete(priorCart);
        assertThat(currentCart.getStatus()).isEqualTo(CartStatus.CHECKED_OUT);
        verify(cartRepository, times(1)).save(currentCart);
    }

    @Test
    @DisplayName("markCartCheckedOut: Does not delete self if already marked CHECKED_OUT")
    void testMarkCartCheckedOut_DoesNotDeleteSelf() {
        Long cartId = 300L;
        Long userId = 42L;

        Cart cart = Cart.create(userId);
        cart.setId(cartId);
        cart.setStatus(CartStatus.CHECKED_OUT);

        when(cartRepository.findById(cartId)).thenReturn(Optional.of(cart));
        when(cartRepository.findByUserIdAndStatus(userId, CartStatus.CHECKED_OUT)).thenReturn(Optional.of(cart));

        cartPersistenceService.markCartCheckedOut(cartId);

        verify(cartRepository, never()).delete(any());
        verify(cartRepository, times(1)).save(cart);
    }

    @Test
    @DisplayName("markCartCheckedOut: Non-existent cart throws CartNotFoundException")
    void testMarkCartCheckedOut_CartNotFound_ThrowsException() {
        when(cartRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartPersistenceService.markCartCheckedOut(999L))
                .isInstanceOf(CartNotFoundException.class)
                .hasMessageContaining("999");

        verify(cartRepository, never()).save(any());
    }
}

