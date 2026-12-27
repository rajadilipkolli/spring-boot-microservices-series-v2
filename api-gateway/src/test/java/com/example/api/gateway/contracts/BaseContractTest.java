/***
<p>
    Licensed under MIT License Copyright (c) 2026 Raja Kolli.
</p>
***/

package com.example.api.gateway.contracts;

import static io.restassured.config.RedirectConfig.redirectConfig;

import com.example.api.gateway.config.ContainerConfig;
import io.restassured.RestAssured;
import java.net.URL;
import java.util.List;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.Request;
import org.springframework.cloud.client.loadbalancer.RequestDataContext;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Flux;
import sh.stubborn.contract.stubrunner.StubFinder;
import sh.stubborn.contract.stubrunner.StubNotFoundException;
import sh.stubborn.contract.stubrunner.StubsMode;
import sh.stubborn.contract.stubrunner.spring.AutoConfigureStubRunner;

/**
 * Base test class for Spring Cloud Contract verification in {@code api-gateway}. Loads downstream
 * provider stubs via Stub Runner and configures RestAssured against the running gateway test
 * server.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.cloud.discovery.enabled=true",
            "spring.cloud.discovery.reactive.enabled=true",
            "spring.cloud.gateway.server.webflux.discovery.locator.enabled=false"
        })
@AutoConfigureStubRunner(
        ids = {
            "com.example.catalogservice:catalog-service:+:stubs:0",
            "com.example.orderservice:order-service:+:stubs:0",
            "com.example.paymentservice:payment-service:+:stubs:0",
            "com.example.inventoryservice:inventory-service:+:stubs:0"
        },
        stubsMode = StubsMode.LOCAL)
@ActiveProfiles("test")
@Import({ContainerConfig.class, BaseContractTest.StubLoadBalancerConfig.class})
public abstract class BaseContractTest {

    @LocalServerPort private int port;

    @BeforeEach
    void setupContractTest() {
        RestAssured.baseURI = "http://localhost:" + port;
        RestAssured.config = RestAssured.config().redirect(redirectConfig().followRedirects(false));
    }

    @AfterEach
    void resetContractClient() {
        RestAssured.reset();
    }

    @TestConfiguration
    static class StubLoadBalancerConfig {

        @Bean
        @Primary
        ServiceInstanceListSupplier stubServiceInstanceListSupplier(StubFinder stubFinder) {
            return new ServiceInstanceListSupplier() {
                @Override
                public @NonNull String getServiceId() {
                    return "stub-runner";
                }

                @Override
                public Flux<List<ServiceInstance>> get() {
                    return Flux.empty();
                }

                @Override
                public @NonNull Flux<List<ServiceInstance>> get(@NonNull Request request) {
                    if (request.getContext() instanceof RequestDataContext ctx) {
                        String path = ctx.getClientRequest().getUrl().getPath();
                        if (path != null && path.length() > 1) {
                            String serviceId = path.substring(1).split("/", 2)[0];
                            try {
                                URL stubUrl = stubFinder.findStubUrl(serviceId);
                                if (stubUrl != null) {
                                    return Flux.just(
                                            List.of(
                                                    new DefaultServiceInstance(
                                                            serviceId + "-stub",
                                                            serviceId,
                                                            stubUrl.getHost(),
                                                            stubUrl.getPort(),
                                                            false)));
                                }
                            } catch (StubNotFoundException ignored) {
                                // fall through to empty
                            }
                        }
                    }
                    return Flux.empty();
                }
            };
        }
    }
}
