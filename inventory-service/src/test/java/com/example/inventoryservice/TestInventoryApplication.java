/***
<p>
    Licensed under MIT License Copyright (c) 2023-2025 Raja Kolli.
</p>
***/

package com.example.inventoryservice;

import com.example.inventoryservice.inventory.shared.SQLContainersConfig;
import com.example.inventoryservice.inventory.utils.AppConstants;
import io.github.rajadilipkolli.common.test.CommonKafkaContainersConfig;
import org.springframework.boot.SpringApplication;

public class TestInventoryApplication {

    static void main(String[] args) {
        SpringApplication.from(InventoryServiceApplication::main)
                .with(CommonKafkaContainersConfig.class, SQLContainersConfig.class)
                .withAdditionalProfiles(AppConstants.PROFILE_TEST)
                .run(args);
    }
}
