/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.common.multitenancy.TenantProperties;
import com.example.paymentservice.jooq.tables.records.CustomersRecord;
import com.example.paymentservice.repositories.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class InitializerTest {

    @Mock private CustomerRepository customerRepository;

    private Initializer initializer;
    @Mock private TenantProperties tenantProperties;

    /**
     * Creates the initializer with a mock repository and treats the retail customer as already
     * present.
     */
    @BeforeEach
    void setUp() {
        initializer = new Initializer(customerRepository, tenantProperties);
        given(customerRepository.existsByEmail("retailstore@gmail.com")).willReturn(true);
        given(tenantProperties.getDefaultTenant()).willReturn("default");
    }

    /**
     * Verifies that startup does not insert the Raja customer when that customer already exists.
     */
    @Test
    void skipsExistingRajaCustomer() {
        given(customerRepository.existsByEmail("rajakolli@gmail.com")).willReturn(true);

        initializer.run();

        verify(customerRepository, never()).saveCustomer(any(CustomersRecord.class));
    }

    /** Verifies that startup inserts the Raja customer when the email lookup finds no match. */
    @Test
    void createsMissingRajaCustomer() {
        given(customerRepository.existsByEmail("rajakolli@gmail.com")).willReturn(false);

        initializer.run();

        verify(customerRepository)
                .saveCustomer(
                        argThat(customer -> "rajakolli@gmail.com".equals(customer.getEmail())));
    }

    /**
     * Verifies that a duplicate-key race is tolerated when a second lookup finds the Raja customer.
     */
    @Test
    void acceptsDuplicateKeyOnlyWhenRajaCustomerNowExists() {
        given(customerRepository.existsByEmail("rajakolli@gmail.com")).willReturn(false, true);
        given(customerRepository.saveCustomer(any(CustomersRecord.class)))
                .willThrow(new DuplicateKeyException("duplicate customer"));

        assertThatCode(() -> initializer.run()).doesNotThrowAnyException();
        verify(customerRepository, times(2)).existsByEmail("rajakolli@gmail.com");
    }

    /** Verifies that a duplicate-key failure propagates when the Raja customer remains absent. */
    @Test
    void propagatesDuplicateKeyWhenRajaCustomerIsStillMissing() {
        given(customerRepository.existsByEmail("rajakolli@gmail.com")).willReturn(false);
        DuplicateKeyException failure = new DuplicateKeyException("unrelated duplicate key");
        given(customerRepository.saveCustomer(any(CustomersRecord.class))).willThrow(failure);

        assertThatThrownBy(() -> initializer.run()).isSameAs(failure);
    }

    /** Verifies that customer data-integrity failures other than duplicate keys propagate. */
    @Test
    void propagatesOtherIntegrityFailures() {
        assertSaveFailurePropagates(new DataIntegrityViolationException("invalid customer"));
    }

    /** Verifies that database access failures during customer creation propagate. */
    @Test
    void propagatesDatabaseFailures() {
        assertSaveFailurePropagates(new DataAccessResourceFailureException("database unavailable"));
    }

    /**
     * Asserts that a failed Raja customer insert propagates the original exception without another
     * lookup.
     *
     * @param failure the repository save failure to simulate
     */
    private void assertSaveFailurePropagates(RuntimeException failure) {
        given(customerRepository.existsByEmail("rajakolli@gmail.com")).willReturn(false);
        given(customerRepository.saveCustomer(any(CustomersRecord.class))).willThrow(failure);

        assertThatThrownBy(() -> initializer.run()).isSameAs(failure);
        verify(customerRepository).existsByEmail("rajakolli@gmail.com");
    }
}
