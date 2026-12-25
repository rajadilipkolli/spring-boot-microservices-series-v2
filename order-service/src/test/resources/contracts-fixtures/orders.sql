-- Use separate rows so deleting an order cannot affect the update contract.
SET LOCAL app.current_tenant = 'default';

INSERT INTO orders (id, tenant_id, customer_id, status, source, version,
                    delivery_address_line1, delivery_address_city, delivery_address_state,
                    delivery_address_zip_code, delivery_address_country)
VALUES (901, 'default', 1, 'NEW', 'WEB', 0, '123 Main St', 'Springfield', 'IL', '62701', 'US'),
       (902, 'default', 1, 'NEW', 'WEB', 0, '123 Main St', 'Springfield', 'IL', '62701', 'US');

INSERT INTO order_items (id, order_id, tenant_id, product_code, quantity, product_price)
VALUES (901, 901, 'default', 'P001', 1, 49.99),
       (902, 902, 'default', 'P001', 1, 49.99);
