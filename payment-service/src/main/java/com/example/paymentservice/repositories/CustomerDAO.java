/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.repositories;

import static com.example.paymentservice.jooq.Tables.CUSTOMERS;

import ch.martinelli.oss.jooqspring.JooqDAO;
import com.example.common.multitenancy.TenantProperties;
import com.example.paymentservice.jooq.tables.Customers;
import com.example.paymentservice.jooq.tables.records.CustomersRecord;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.jooq.DSLContext;
import org.jooq.OrderField;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class CustomerDAO extends JooqDAO<Customers, CustomersRecord, Long> {

    private final TenantProperties tenantProperties;

    public CustomerDAO(DSLContext dslContext) {
        this(dslContext, new TenantProperties());
    }

    /**
     * Constructs a new JooqRepository with the specified DSLContext and multitenancy settings.
     *
     * @param dslContext the DSLContext to be used for database operations
     * @param tenantProperties multitenancy configuration
     */
    @Autowired
    public CustomerDAO(DSLContext dslContext, TenantProperties tenantProperties) {
        super(dslContext, CUSTOMERS);
        this.tenantProperties = tenantProperties;
    }

    private String currentTenant() {
        return PaymentTenantSupport.currentTenant(tenantProperties);
    }

    @Override
    public Optional<CustomersRecord> findById(Long id) {
        return dslContext
                .selectFrom(table)
                .where(CUSTOMERS.ID.eq(id).and(CUSTOMERS.TENANT_ID.eq(currentTenant())))
                .fetchOptional();
    }

    @Override
    public List<CustomersRecord> findAll(int offset, int limit, List<OrderField<?>> orderFields) {
        return findAll(CUSTOMERS.TENANT_ID.eq(currentTenant()), offset, limit, orderFields);
    }

    @Override
    public int count() {
        return count(CUSTOMERS.TENANT_ID.eq(currentTenant()));
    }

    @Override
    @Transactional
    public int deleteById(Long id) {
        return dslContext
                .deleteFrom(table)
                .where(CUSTOMERS.ID.eq(id).and(CUSTOMERS.TENANT_ID.eq(currentTenant())))
                .execute();
    }

    /**
     * Finds an active customer by its identifier.
     *
     * @param id the customer identifier
     * @return the matching active record, or empty if absent or deleted
     * @throws org.springframework.dao.DataAccessException if the database query fails
     */
    public Optional<CustomersRecord> findActiveById(Long id) {
        return dslContext
                .selectFrom(table)
                .where(
                        CUSTOMERS
                                .ID
                                .eq(id)
                                .and(CUSTOMERS.DELETED.isFalse())
                                .and(CUSTOMERS.TENANT_ID.eq(currentTenant())))
                .fetchOptional();
    }

    /**
     * Fetches a sorted slice of active customer records.
     *
     * @param offset the number of rows to skip
     * @param limit the maximum number of rows to return
     * @param orderFields the sort expressions to apply
     * @return the requested active customer records
     */
    public List<CustomersRecord> findActiveAll(
            int offset, int limit, List<OrderField<?>> orderFields) {
        return findAll(
                CUSTOMERS.DELETED.isFalse().and(CUSTOMERS.TENANT_ID.eq(currentTenant())),
                offset,
                limit,
                orderFields);
    }

    /** Returns the total number of active customers. */
    public int countActive() {
        return count(CUSTOMERS.DELETED.isFalse().and(CUSTOMERS.TENANT_ID.eq(currentTenant())));
    }

    /**
     * Finds an active customer by exact name.
     *
     * @return the matching active customer, or empty if no active name matches
     * @throws org.springframework.dao.DataAccessException if the database query fails
     */
    public Optional<CustomersRecord> findByName(String name) {
        return dslContext
                .selectFrom(table)
                .where(
                        CUSTOMERS
                                .NAME
                                .eq(name)
                                .and(CUSTOMERS.DELETED.isFalse())
                                .and(CUSTOMERS.TENANT_ID.eq(currentTenant())))
                .fetchOptional();
    }

    /**
     * Finds an active customer by exact normalized email; no normalization is performed here.
     *
     * @return the matching active customer, or empty if no active email matches
     * @throws org.springframework.dao.DataAccessException if the database query fails
     */
    public Optional<CustomersRecord> findByEmail(String normalizedEmail) {
        return dslContext
                .selectFrom(table)
                .where(
                        CUSTOMERS
                                .EMAIL
                                .eq(normalizedEmail)
                                .and(CUSTOMERS.DELETED.isFalse())
                                .and(CUSTOMERS.TENANT_ID.eq(currentTenant())))
                .fetchOptional();
    }

    /**
     * Soft deletes an active customer by ID, incrementing its version without changing balances.
     * Database failures propagate.
     *
     * @param id the customer identifier
     * @return one if marked deleted, or zero if absent or already deleted
     */
    @Transactional
    public int softDeleteById(Long id) {
        return dslContext
                .update(CUSTOMERS)
                .set(CUSTOMERS.DELETED, true)
                .set(CUSTOMERS.VERSION, CUSTOMERS.VERSION.plus(1))
                .where(
                        CUSTOMERS
                                .ID
                                .eq(id)
                                .and(CUSTOMERS.DELETED.isFalse())
                                .and(CUSTOMERS.TENANT_ID.eq(currentTenant())))
                .execute();
    }

    /**
     * Checks if a customer exists by email.
     *
     * @return true if a customer with the given email exists, false otherwise
     * @throws org.springframework.dao.DataAccessException if the database query fails
     */
    public boolean existsByEmail(String email) {
        return dslContext.fetchExists(
                table, CUSTOMERS.EMAIL.eq(email).and(CUSTOMERS.TENANT_ID.eq(currentTenant())));
    }

    /**
     * Deletes all customers for the active tenant.
     *
     * @return the number of deleted customer rows
     */
    @Transactional
    public int deleteAll() {
        return dslContext
                .deleteFrom(table)
                .where(CUSTOMERS.TENANT_ID.eq(currentTenant()))
                .execute();
    }

    /**
     * Atomically moves the amount from available to reserved balance and increments the customer
     * version. An exact available balance match is sufficient; database failures propagate.
     *
     * @return true if the customer was updated, false if absent, deleted, or available funds are
     *     insufficient
     */
    @Transactional
    public boolean reserveFunds(Long customerId, BigDecimal amount) {
        int updated =
                dslContext
                        .update(Customers.CUSTOMERS)
                        .set(
                                Customers.CUSTOMERS.AMOUNT_AVAILABLE,
                                Customers.CUSTOMERS.AMOUNT_AVAILABLE.subtract(amount))
                        .set(
                                Customers.CUSTOMERS.AMOUNT_RESERVED,
                                Customers.CUSTOMERS.AMOUNT_RESERVED.add(amount))
                        .set(Customers.CUSTOMERS.VERSION, Customers.CUSTOMERS.VERSION.plus(1))
                        .where(Customers.CUSTOMERS.ID.eq(customerId))
                        .and(Customers.CUSTOMERS.TENANT_ID.eq(currentTenant()))
                        .and(Customers.CUSTOMERS.AMOUNT_AVAILABLE.ge(amount))
                        .and(Customers.CUSTOMERS.DELETED.isFalse())
                        .execute();
        return updated > 0;
    }

    /**
     * Atomically deducts the amount from reserved balance and increments the customer version. An
     * exact reserved balance match is sufficient; database failures propagate.
     *
     * @return true if the customer was updated, false if absent or reserved funds are insufficient
     */
    @Transactional
    public boolean captureFunds(Long customerId, BigDecimal amount) {
        int updated =
                dslContext
                        .update(Customers.CUSTOMERS)
                        .set(
                                Customers.CUSTOMERS.AMOUNT_RESERVED,
                                Customers.CUSTOMERS.AMOUNT_RESERVED.subtract(amount))
                        .set(Customers.CUSTOMERS.VERSION, Customers.CUSTOMERS.VERSION.plus(1))
                        .where(Customers.CUSTOMERS.ID.eq(customerId))
                        .and(Customers.CUSTOMERS.TENANT_ID.eq(currentTenant()))
                        .and(Customers.CUSTOMERS.AMOUNT_RESERVED.ge(amount))
                        .execute();
        return updated > 0;
    }

    /**
     * Atomically moves the amount from reserved to available balance and increments the customer
     * version. An exact reserved balance match is sufficient; database failures propagate.
     *
     * @return true if the customer was updated, false if absent or reserved funds are insufficient
     */
    @Transactional
    public boolean releaseFunds(Long customerId, BigDecimal amount) {
        int updated =
                dslContext
                        .update(Customers.CUSTOMERS)
                        .set(
                                Customers.CUSTOMERS.AMOUNT_RESERVED,
                                Customers.CUSTOMERS.AMOUNT_RESERVED.subtract(amount))
                        .set(
                                Customers.CUSTOMERS.AMOUNT_AVAILABLE,
                                Customers.CUSTOMERS.AMOUNT_AVAILABLE.add(amount))
                        .set(Customers.CUSTOMERS.VERSION, Customers.CUSTOMERS.VERSION.plus(1))
                        .where(Customers.CUSTOMERS.ID.eq(customerId))
                        .and(Customers.CUSTOMERS.TENANT_ID.eq(currentTenant()))
                        .and(Customers.CUSTOMERS.AMOUNT_RESERVED.ge(amount))
                        .execute();
        return updated > 0;
    }
}
