-- Each verifier gets a fresh customer so updates and soft deletes cannot affect other tests.
SET LOCAL app.current_tenant = 'default';

INSERT INTO payment.customers (id, tenant_id, name, email, phone, address_line1, city, state,
                               zip_code, country, amount_available, amount_reserved, version)
VALUES (1, 'default', 'contract-lookup', 'retail@example.com', '1234567890', '100 Main St',
        'Austin', 'TX', '78701', 'USA', 2500, 0, 0);
