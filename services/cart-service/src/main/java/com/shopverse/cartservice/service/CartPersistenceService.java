package com.shopverse.cartservice.service;

import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.exception.CartNotFoundException;
import com.shopverse.cartservice.repository.CartRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spring-managed persistence service dedicated to atomic database transactions for shopping carts.
 * <p>
 * Separating transactional database operations into this dedicated bean ensures that methods
 * are invoked through the Spring AOP proxy, guaranteeing that database transaction boundaries
 * are strictly enforced, while long-running remote calls (such as Order Service HTTP calls)
 * remain safely outside any database transaction.
 * </p>
 */
@Service
public class CartPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(CartPersistenceService.class);

    private final CartRepository cartRepository;

    public CartPersistenceService(CartRepository cartRepository) {
        this.cartRepository = cartRepository;
    }

    /**
     * Atomically transitions the specified active cart to CHECKED_OUT within a dedicated database transaction.
     * <p>
     * Due to the database unique constraint uq_carts_user_status(user_id, status), any existing
     * historical CHECKED_OUT cart for the user must be removed first before transitioning this cart.
     * Running inside a Spring-managed transaction ensures that the deletion of the old checked-out
     * cart and the status update of the active cart commit atomically or roll back completely upon error.
     * </p>
     *
     * @param cartId the ID of the cart to mark as checked out
     */
    @Transactional
    public void markCartCheckedOut(Long cartId) {
        Cart cart = cartRepository.findById(cartId)
                .orElseThrow(() -> new CartNotFoundException("Cart not found: " + cartId));

        cartRepository.findByUserIdAndStatus(cart.getUserId(), CartStatus.CHECKED_OUT)
                .filter(oldCheckedOut -> !oldCheckedOut.getId().equals(cart.getId()))
                .ifPresent(oldCheckedOut -> {
                    cartRepository.delete(oldCheckedOut);
                    cartRepository.flush();
                });

        cart.setStatus(CartStatus.CHECKED_OUT);
        cartRepository.save(cart);
        cartRepository.flush();
        log.info("Cart {} transitioned to CHECKED_OUT for user {}", cartId, cart.getUserId());
    }
}

