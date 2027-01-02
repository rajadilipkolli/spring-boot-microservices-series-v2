/*
 * Licensed under the MIT License.
 * Copyright (c) 2026 Raja Kolli.
 */

package com.example.e2e;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;

import com.example.e2e.auth.KeycloakAuthClient;
import com.example.e2e.config.E2EConfig;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("E2E - Negative API Contract Checks (400/401/404)")
class NegativeApiContractE2ETest {

    private static String userToken;

    @BeforeAll
    static void setup() {
        RestAssured.baseURI = E2EConfig.getBaseUrl();
        userToken = KeycloakAuthClient.getDefaultUserToken();
    }

    @Test
    @DisplayName("Unauthenticated requests to protected APIs return 401")
    void unauthenticatedRequestsReturn401() {
        given().when().get("/order-service/api/orders").then().statusCode(401);
        given().when().get("/payment-service/api/customers").then().statusCode(401);
    }

    @Test
    @DisplayName("Invalid bearer token is rejected with 401")
    void invalidBearerTokenReturns401() {
        given().header("Authorization", "Bearer invalid-token-value")
                .when()
                .get("/order-service/api/orders")
                .then()
                .statusCode(401);
    }

    @Test
    @DisplayName("Missing order/product/customer returns 404")
    void missingResourcesReturn404() {
        given().header("Authorization", "Bearer " + userToken)
                .when()
                .get("/order-service/api/orders/999999999999999999")
                .then()
                .statusCode(404);

        given().header("Authorization", "Bearer " + userToken)
                .when()
                .get("/catalog-service/api/catalog/product-code/DOES-NOT-EXIST-E2E")
                .then()
                .statusCode(anyOf(is(404), is(400)));
    }

    @Test
    @DisplayName("Invalid order payload returns 400")
    void invalidOrderPayloadReturns400() {
        given().header("Authorization", "Bearer " + userToken)
                .contentType(ContentType.JSON)
                .body("{}")
                .when()
                .post("/order-service/api/orders")
                .then()
                .statusCode(400);
    }
}
