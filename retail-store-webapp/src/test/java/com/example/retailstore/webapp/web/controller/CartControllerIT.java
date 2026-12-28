package com.example.retailstore.webapp.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.example.retailstore.webapp.common.AbstractIntegrationTest;
import com.example.retailstore.webapp.model.CartItem;
import com.example.retailstore.webapp.model.CartState;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class CartControllerIT extends AbstractIntegrationTest {

    /**
     * Verifies a cart posted with CSRF protection can be retrieved from the same session.
     */
    @Test
    void cartDataShouldBeStoredInSession() {
        CartItem item = new CartItem("PROD-1", "Product 1", BigDecimal.TEN, 1);
        CartState cart =
                new CartState(List.of(item), BigDecimal.TEN, UUID.randomUUID().toString());
        String requestJson = jsonMapper.writeValueAsString(cart);

        var postResult = mockMvcTester
                .post()
                .uri("/api/cart")
                .with(csrf())
                .with(user("user"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestJson)
                .exchange();
        assertThat(postResult).hasStatus(HttpStatus.OK);
        var sessionCookie = postResult.getResponse().getCookie("SESSION");
        assertThat(sessionCookie).as("Spring Session cookie from the cart POST").isNotNull();

        mockMvcTester
                .get()
                .uri("/api/cart")
                .cookie(sessionCookie)
                .with(user("user"))
                .assertThat()
                .hasStatus(HttpStatus.OK)
                .bodyJson()
                .convertTo(CartState.class)
                .satisfies(cartState -> {
                    assertThat(cartState).isNotNull();
                    assertThat(cartState.items()).hasSize(1);
                    assertThat(cartState.items().getFirst().productCode()).isEqualTo("PROD-1");
                    assertThat(cartState.items().getFirst().quantity()).isEqualTo(1);
                });
    }
}
