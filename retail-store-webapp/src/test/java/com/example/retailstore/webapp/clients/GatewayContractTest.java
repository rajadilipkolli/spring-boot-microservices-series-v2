package com.example.retailstore.webapp.clients;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.retailstore.webapp.clients.catalog.CatalogServiceClient;
import com.example.retailstore.webapp.clients.customer.CustomerServiceClient;
import com.example.retailstore.webapp.clients.inventory.InventoryServiceClient;
import com.example.retailstore.webapp.clients.order.Address;
import com.example.retailstore.webapp.clients.order.CreateOrderRequest;
import com.example.retailstore.webapp.clients.order.OrderItemRequest;
import com.example.retailstore.webapp.clients.order.OrderServiceClient;
import com.example.retailstore.webapp.config.ApplicationProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.contract.stubrunner.StubFinder;
import org.springframework.cloud.contract.stubrunner.spring.AutoConfigureStubRunner;
import org.springframework.cloud.contract.stubrunner.spring.StubRunnerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AccessToken;

@SpringBootTest(
        classes = GatewayContractTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = "spring.config.name=contract-test")
@AutoConfigureStubRunner(
        ids = "com.example.microservices:api-gateway:0.0.1-SNAPSHOT:stubs:0",
        stubsMode = StubRunnerProperties.StubsMode.LOCAL)
class GatewayContractTest {
    @Autowired
    private CatalogServiceClient catalog;

    @Autowired
    private OrderServiceClient orders;

    @Autowired
    private CustomerServiceClient customers;

    @Autowired
    private InventoryServiceClient inventories;

    @Test
    void listsProducts() {
        var page = catalog.getProducts(0);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.data()).singleElement().satisfies(product -> {
            assertThat(product.id()).isEqualTo(1L);
            assertThat(product.productCode()).isEqualTo("P001");
            assertThat(product.price()).isEqualByComparingTo("49.99");
            assertThat(product.inStock()).isTrue();
        });
        assertThat(page.hasNext()).isFalse();
        assertThat(page.hasPrevious()).isFalse();
    }

    @Test
    void createsOrder() {
        var request = new CreateOrderRequest(
                List.of(new OrderItemRequest("P001", 1, new BigDecimal("49.99"))),
                null,
                new Address("123 Main St", "Apt 1", "Springfield", "IL", "62701", "US"));
        var confirmation = orders.createOrder(request.withCustomerId(1L));
        assertThat(confirmation.orderId()).isEqualTo(1001L);
        assertThat(confirmation.customerId()).isEqualTo(1L);
        assertThat(confirmation.status()).isEqualTo("NEW");
    }

    @Test
    void findsCustomerByName() {
        var customer = customers.getCustomerByName("retail");
        assertThat(customer.customerId()).isEqualTo(1L);
        assertThat(customer.name()).isEqualTo("retail");
        assertThat(customer.email()).isEqualTo("retail@example.com");
    }

    @Test
    void listsInventory() {
        var page = inventories.getInventories(0);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.data()).singleElement().satisfies(inv -> {
            assertThat(inv.id()).isEqualTo(1L);
            assertThat(inv.productCode()).isEqualTo("P001");
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(ClientsConfig.class)
    static class Config {
        @Bean
        ApplicationProperties applicationProperties(StubFinder stubs) {
            return new ApplicationProperties(stubs.findStubUrl("api-gateway").toString());
        }

        @Bean
        OAuth2AuthorizedClientManager authorizedClientManager() {
            var manager = mock(OAuth2AuthorizedClientManager.class);
            var client = mock(OAuth2AuthorizedClient.class);
            when(client.getAccessToken())
                    .thenReturn(new OAuth2AccessToken(
                            OAuth2AccessToken.TokenType.BEARER,
                            "contract-token",
                            Instant.now(),
                            Instant.now().plusSeconds(3600)));
            when(manager.authorize(any())).thenReturn(client);
            return manager;
        }
    }
}
