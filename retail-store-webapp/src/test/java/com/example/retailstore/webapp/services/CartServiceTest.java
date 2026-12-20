/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/
package com.example.retailstore.webapp.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.retailstore.webapp.model.CartItem;
import com.example.retailstore.webapp.model.CartState;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CartServiceTest {

    private CartService cartService;

    @BeforeEach
    void setUp() {
        cartService = new CartService();
    }

    @Test
    @DisplayName("Should initialize empty cart when no cart exists")
    void shouldInitializeEmptyCart() {
        CartState cart = cartService.getOrCreateCart(null);

        assertThat(cart).isNotNull();
        assertThat(cart.items()).isEmpty();
        assertThat(cart.totalAmount()).isEqualTo(BigDecimal.ZERO);
        assertThat(cart.revision()).isNotBlank();
    }

    @Test
    @DisplayName("Should return existing cart when present")
    void shouldReturnExistingCart() {
        CartState initial = cartService.getOrCreateCart(null);
        CartState retrieved = cartService.getOrCreateCart(initial);

        assertThat(retrieved).isSameAs(initial);
    }

    @Test
    @DisplayName("Should update cart when revision matches")
    void shouldUpdateCartWhenRevisionMatches() {
        CartState initial = cartService.getOrCreateCart(null);

        List<CartItem> items = List.of(new CartItem("P100", "Product 100", BigDecimal.valueOf(10.50), 2));
        CartState toUpdate = new CartState(items, BigDecimal.valueOf(21.00), initial.revision());

        Optional<CartState> updated = cartService.updateCart(initial, toUpdate);

        assertThat(updated).isPresent();
        assertThat(updated.get().items()).hasSize(1);
        assertThat(updated.get().totalAmount()).isEqualTo(BigDecimal.valueOf(21.00));
        assertThat(updated.get().revision()).isNotEqualTo(initial.revision());
    }

    @Test
    @DisplayName("Should reject update when revision is stale")
    void shouldRejectUpdateWhenRevisionIsStale() {
        CartState initial = cartService.getOrCreateCart(null);

        CartState staleUpdate = new CartState(List.of(), BigDecimal.ZERO, "stale-revision-identifier");
        Optional<CartState> result = cartService.updateCart(initial, staleUpdate);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Should allow delete when revision matches")
    void shouldDeleteCartWhenRevisionMatches() {
        CartState initial = cartService.getOrCreateCart(null);

        assertThat(cartService.canDelete(initial, initial.revision())).isTrue();
    }

    @Test
    @DisplayName("Should reject delete when revision is stale")
    void shouldRejectDeleteWhenRevisionIsStale() {
        CartState initial = cartService.getOrCreateCart(null);

        assertThat(cartService.canDelete(initial, "wrong-revision")).isFalse();
    }
}
