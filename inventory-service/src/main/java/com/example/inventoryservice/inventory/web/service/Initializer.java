/***
<p>
    Licensed under MIT License Copyright (c) 2021-2025 Raja Kolli.
</p>
***/

package com.example.inventoryservice.inventory.web.service;

import com.example.common.multitenancy.TenantContext;
import com.example.common.multitenancy.TenantProperties;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
class Initializer implements CommandLineRunner {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    private final InventoryRepository inventoryRepository;
    private final TenantProperties tenantProperties;

    Initializer(InventoryRepository inventoryRepository) {
        this(inventoryRepository, new TenantProperties());
    }

    @Autowired
    Initializer(InventoryRepository inventoryRepository, TenantProperties tenantProperties) {
        this.inventoryRepository = inventoryRepository;
        this.tenantProperties = tenantProperties;
    }

    @Override
    public void run(String... args) {
        log.info("Running Initializer.....");
        String defaultTenant = tenantProperties.getDefaultTenant();
        String tenantId =
                (defaultTenant == null || defaultTenant.isBlank()) ? "default" : defaultTenant;
        TenantContext.runWithTenant(
                tenantId,
                () -> {
                    if (this.inventoryRepository.count() == 0) {
                        SecureRandom r = new SecureRandom();
                        List<Inventory> inventoryList = new ArrayList<>();
                        for (int i = 0; i < 100; i++) {
                            int count = r.nextInt(1000);
                            Inventory inventory =
                                    new Inventory()
                                            .setProductCode("Product" + i)
                                            .setAvailableQuantity(count);
                            inventoryList.add(inventory);
                        }
                        inventoryRepository.saveAll(inventoryList);
                    }
                });
    }
}
