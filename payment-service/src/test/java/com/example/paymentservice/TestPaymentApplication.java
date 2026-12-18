/*** Licensed under MIT License Copyright (c) 2023-2024 Raja Kolli. ***/
package com.example.paymentservice;

import com.example.paymentservice.utils.AppConstants;
import io.github.rajadilipkolli.common.test.CommonKafkaContainersConfig;
import io.github.rajadilipkolli.common.test.CommonPostgresqlContainersConfig;
import org.springframework.boot.SpringApplication;

public class TestPaymentApplication {

    static void main(String[] args) {
        SpringApplication.from(PaymentApplication::main)
                .with(CommonPostgresqlContainersConfig.class, CommonKafkaContainersConfig.class)
                .withAdditionalProfiles(AppConstants.PROFILE_LOCAL)
                .run(args);
    }
}
