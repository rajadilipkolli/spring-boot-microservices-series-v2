/***
<p>
    Licensed under MIT License Copyright (c) 2023-2026 Raja Kolli.
</p>
***/

package com.example.orderservice;

import com.example.orderservice.utils.AppConstants;
import io.github.rajadilipkolli.common.test.CommonKafkaContainersConfig;
import io.github.rajadilipkolli.common.test.CommonPostgresqlContainersConfig;
import org.springframework.boot.SpringApplication;

public class TestOrderServiceApplication {

    static void main(String[] args) {
        SpringApplication.from(OrderServiceApplication::main)
                .with(CommonKafkaContainersConfig.class, CommonPostgresqlContainersConfig.class)
                .withAdditionalProfiles(AppConstants.PROFILE_LOCAL)
                .run(args);
    }
}
