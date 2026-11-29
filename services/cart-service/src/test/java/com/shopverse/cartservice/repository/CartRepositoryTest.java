package com.shopverse.cartservice.repository;

import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartItem;
import com.shopverse.cartservice.entity.CartStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CartRepositoryTest {

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @BeforeEach
    void setUp() {
        cartItemRepository.deleteAll();
        cartRepository.deleteAll();
    }

    @Test
    @DisplayName("Persist cart with items and fetch by user ID and ACTIVE status")
    void testSaveAndFindByUserIdAndStatus() {
        Cart cart = Cart.create(100L);
        CartItem item1 = CartItem.create(cart, 1L, 2);
        CartItem item2 = CartItem.create(cart, 2L, 1);
        cart.addItem(item1);
        cart.addItem(item2);

        Cart saved = cartRepository.saveAndFlush(cart);
        assertThat(saved.getId()).isNotNull();

        Optional<Cart> fetched = cartRepository.findByUserIdAndStatus(100L, CartStatus.ACTIVE);
        assertThat(fetched).isPresent();
        assertThat(fetched.get().getItems()).hasSize(2);
        assertThat(fetched.get().getStatus()).isEqualTo(CartStatus.ACTIVE);
    }

    @Test
    @DisplayName("Prevent duplicate active carts for the same user via unique constraint")
    void testEnforceOneActiveCartPerUser() {
        Cart cart1 = Cart.create(200L);
        cartRepository.saveAndFlush(cart1);

        Cart cart2 = Cart.create(200L);
        assertThatThrownBy(() -> cartRepository.saveAndFlush(cart2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Allow multiple carts for the same user if previous carts are CHECKED_OUT")
    void testAllowNewActiveCartAfterCheckout() {
        Cart cart1 = Cart.create(300L);
        cart1.setStatus(CartStatus.CHECKED_OUT);
        cartRepository.saveAndFlush(cart1);

        Cart cart2 = Cart.create(300L);
        Cart saved2 = cartRepository.saveAndFlush(cart2);
        assertThat(saved2.getId()).isNotNull();
        assertThat(saved2.getStatus()).isEqualTo(CartStatus.ACTIVE);
    }

    @Test
    @DisplayName("Prevent duplicate product rows in the same cart via unique constraint")
    void testPreventDuplicateProductInSameCart() {
        Cart cart = Cart.create(400L);
        CartItem item1 = CartItem.create(cart, 10L, 2);
        cart.addItem(item1);
        cartRepository.saveAndFlush(cart);

        CartItem duplicateItem = CartItem.create(cart, 10L, 3);
        assertThatThrownBy(() -> cartItemRepository.saveAndFlush(duplicateItem))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

