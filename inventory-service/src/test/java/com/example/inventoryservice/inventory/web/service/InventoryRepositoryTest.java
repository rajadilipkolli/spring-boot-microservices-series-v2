/***
<p>
    Licensed under MIT License Copyright (c) 2023-2025 Raja Kolli.
</p>
***/

package com.example.inventoryservice.inventory.web.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.common.multitenancy.data.TenantDataAutoConfiguration;
import com.example.inventoryservice.inventory.shared.SQLContainersConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest(
        properties = {
            "spring.jpa.hibernate.ddl-auto=validate",
            "spring.cloud.config.enabled=false"
        })
@Import(SQLContainersConfig.class)
@ImportAutoConfiguration(TenantDataAutoConfiguration.class)
@AutoConfigureTestDatabase
class InventoryRepositoryTest {

    @Autowired private DataSource datasource;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private JdbcClient jdbcClient;

    @Test
    void dataSource() throws SQLException {
        assertThat(datasource.unwrap(HikariDataSource.class)).isNotNull();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDeleteByProductCodeWithoutAnExistingTransaction() {
        String productCode = "repository-delete-transaction";
        inventoryRepository.saveAndFlush(new Inventory().setProductCode(productCode).markDeleted());

        inventoryRepository.deleteByProductCode(productCode);

        Integer count =
                jdbcClient
                        .sql("SELECT count(*) FROM inventory WHERE product_code = :productCode")
                        .param("productCode", productCode)
                        .query(Integer.class)
                        .single();
        assertThat(count).isZero();
    }
}
