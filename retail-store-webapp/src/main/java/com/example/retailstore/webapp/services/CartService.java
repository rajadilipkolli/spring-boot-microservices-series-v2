/***
 * <p>
 * Licensed under MIT License Copyright (c) 2026 Raja Kolli.
 * </p>
 ***/
package com.example.retailstore.webapp.services;

import com.example.retailstore.webapp.model.CartState;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class CartService {

    public static final String CART_SESSION_KEY = "CART_SESSION_STATE";

    /** Returns the existing cart, or creates an empty cart with a new revision if absent. */
    public CartState getOrCreateCart(CartState existingCart) {
        if (existingCart != null) {
            return existingCart;
        }
        return new CartState(
                new ArrayList<>(), BigDecimal.ZERO, UUID.randomUUID().toString());
    }

    /**
     * Produces a new cart state with a new revision. If a cart exists and the supplied revision is
     * non-null and differs from its revision, returns empty.
     */
    public Optional<CartState> updateCart(CartState existingCart, CartState cart) {
        if (existingCart != null
                && cart.revision() != null
                && !existingCart.revision().equals(cart.revision())) {
            return Optional.empty();
        }
        return Optional.of(new CartState(
                cart.items(), cart.totalAmount(), UUID.randomUUID().toString()));
    }

    /**
     * Checks whether the cart may be deleted for the supplied revision.
     *
     * @param revision revision to check, or null to delete without checking
     * @return false for a revision mismatch; true otherwise, including when no cart exists
     */
    public boolean canDelete(CartState existingCart, String revision) {
        return existingCart == null
                || revision == null
                || existingCart.revision().equals(revision);
    }
}
