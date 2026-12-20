import { expect, test } from '@playwright/test';

const ADMIN_USER = process.env.E2E_ADMIN_USER || 'retail';
const ADMIN_PASS = process.env.E2E_ADMIN_PASS || 'demo-throwaway-retail-pass';

async function loginWithKeycloak(page: import('@playwright/test').Page, username: string, password: string) {
  await page.goto('/login');
  await page.getByRole('link', { name: /Login with Keycloak/i }).click();
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(password);
  await page.locator('#kc-login').click();
  await page.waitForURL('**/products**');
}

test.describe('RetailStore E2E Flows', () => {
  test('unauthenticated root redirects to login', async ({ page }) => {
    await page.goto('/');
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByText('Login to RetailStore')).toBeVisible();
  });

  test('self-registration, login, and products view', async ({ page }) => {
    const suffix = Date.now().toString().slice(-6);
    const username = `pwuser${suffix}`;
    const password = 'Password@123';

    await page.goto('/login');
    await page.getByRole('link', { name: /Register here/i }).click();
    await expect(page).toHaveURL(/\/registration$/);

    await page.locator('#username').fill(username);
    await page.locator('#email').fill(`${username}@example.com`);
    await page.locator('#firstName').fill('Playwright');
    await page.locator('#lastName').fill('User');
    await page.locator('#password').fill(password);
    await page.locator('#confirmPassword').fill(password);
    await page.locator('#phone').fill('1234567890');
    await page.locator('#addressLine1').fill('100 Main St');
    await page.locator('#city').fill('Austin');
    await page.locator('#state').fill('TX');
    await page.locator('#zipCode').fill('78701');
    await page.locator('#country').fill('USA');

    const registerRespPromise = page.waitForResponse(
      (resp) => resp.url().includes('/api/register') && resp.request().method() === 'POST',
    );
    await page.getByRole('button', { name: /Register/i }).click();
    const registerResp = await registerRespPromise;
    expect(registerResp.status()).toBe(200);

    await loginWithKeycloak(page, username, password);
    await expect(page.getByRole('link', { name: 'Tenants', exact: true })).toHaveCount(0);
    await expect(page.getByRole('link', { name: 'Reassign Tenant', exact: true })).toHaveCount(0);
    await expect(page.locator('#createProductBtn')).toHaveCount(0);

    const adminTenantsResp = await page.goto('/admin/tenants');
    expect(adminTenantsResp?.status()).toBe(403);

    const reassignResp = await page.goto('/admin/tenants/reassign');
    expect(reassignResp?.status()).toBe(403);

    const inventoryResp = await page.goto('/inventory');
    expect(inventoryResp?.status()).toBe(403);
  });

  test('admin onboarding, product creation, cart/orders, and bulk tenant reassignment', async ({ page }) => {
    const suffix = Date.now().toString().slice(-6);
    const tenantId = `pw-tenant-${suffix}`;
    const tenantUser = `pwadmin${suffix}`;
    const productCode = `PW-${suffix}`;

    await loginWithKeycloak(page, ADMIN_USER, ADMIN_PASS);

    // Cart & Orders
    const cartResp = await page.goto('/cart');
    expect(cartResp?.status()).toBe(200);
    const ordersResp = await page.goto('/orders');
    expect(ordersResp?.status()).toBe(200);

    // Onboard Tenant
    await page.goto('/admin/tenants');
    await page.locator('#tenantId').fill(tenantId);
    await page.locator('#initialBalance').fill('5000');
    await page.locator('#username').fill(tenantUser);
    await page.locator('#email').fill(`${tenantUser}@example.com`);
    await page.locator('#firstName').fill('PW');
    await page.locator('#lastName').fill('Tenant');
    await page.locator('#password').fill('Password@123');
    await page.locator('#phone').fill('1234567890');
    await page.locator('#addressLine1').fill('100 Main St');
    await page.locator('#city').fill('Austin');
    await page.locator('#state').fill('TX');
    await page.locator('#zipCode').fill('78701');
    await page.locator('#country').fill('USA');

    const onboardPromise = page.waitForResponse(
      (resp) => resp.url().endsWith('/api/admin/tenants') && resp.request().method() === 'POST',
    );
    await page.locator('#onboardTenantBtn').click();
    const onboardResp = await onboardPromise;
    expect(onboardResp.status()).toBe(201);

    // Duplicate Onboarding -> 409
    await page.locator('#tenantId').fill(tenantId);
    await page.locator('#username').fill(tenantUser);
    await page.locator('#email').fill(`${tenantUser}@example.com`);
    await page.locator('#firstName').fill('PW');
    await page.locator('#lastName').fill('Tenant');
    await page.locator('#password').fill('Password@123');
    await page.locator('#phone').fill('1234567890');
    await page.locator('#addressLine1').fill('100 Main St');
    await page.locator('#city').fill('Austin');
    await page.locator('#state').fill('TX');
    await page.locator('#zipCode').fill('78701');
    await page.locator('#country').fill('USA');
    const dupPromise = page.waitForResponse(
      (resp) => resp.url().endsWith('/api/admin/tenants') && resp.request().method() === 'POST',
    );
    await page.locator('#onboardTenantBtn').click();
    const dupResp = await dupPromise;
    expect(dupResp.status()).toBe(409);

    // Create Product
    await page.goto('/products');
    await page.locator('#productCode').fill(productCode);
    await page.locator('#productName').fill(`PW Product ${suffix}`);
    await page.locator('#price').fill('49.99');
    await page.locator('#description').fill('Created by Playwright E2E');

    const createProductPromise = page.waitForResponse(
      (resp) => resp.url().endsWith('/api/products') && resp.request().method() === 'POST',
    );
    await page.locator('#createProductBtn').click();
    const createProductResp = await createProductPromise;
    expect(createProductResp.status()).toBe(200);

    // Reassign Tenant (Search + Select All + Bulk Update)
    await page.goto('/admin/tenants/reassign');
    await page.locator('#userSearchQuery').fill(tenantUser);

    const searchPromise = page.waitForResponse(
      (resp) => resp.url().includes('/api/admin/tenants/users') && resp.request().method() === 'GET',
    );
    await page.locator('#searchUsersBtn').click();
    const searchResp = await searchPromise;
    expect(searchResp.status()).toBe(200);

    await page.locator(`input.user-select-checkbox[value="${tenantUser}"]`).check();
    await page.locator('#newTenantId').fill('retail');

    const bulkPromise = page.waitForResponse(
      (resp) => resp.url().endsWith('/api/admin/tenants/users') && resp.request().method() === 'PUT',
    );
    await page.locator('#reassignUsersBtn').click();
    const bulkResp = await bulkPromise;
    expect(bulkResp.status()).toBe(200);

    // Create Order from Products -> Cart -> Verify on Orders
    await page.goto('/products');
    await page.getByRole('button', { name: /Add to Cart/i }).first().click();
    await page.goto('/cart');
    const createOrderPromise = page.waitForResponse(
      (resp) => resp.url().endsWith('/api/orders') && resp.request().method() === 'POST',
    );
    await page.getByRole('button', { name: /Place Order/i }).click();
    const createOrderResp = await createOrderPromise;
    expect(createOrderResp.status()).toBe(200);

    await page.goto('/orders');
    const ordersListPromise = page.waitForResponse(
      (resp) => resp.url().includes('/api/orders') && resp.request().method() === 'GET',
    );
    const ordersListResp = await ordersListPromise;
    expect(ordersListResp.status()).toBe(200);
    const ordersBody = await ordersListResp.json();
    expect(ordersBody.totalElements).toBeGreaterThan(0);

    // Re-login as reassigned tenantUser and verify products load under retail
    await page.getByRole('button', { name: /Logout/i }).click();
    await loginWithKeycloak(page, tenantUser, 'Password@123');
    const tenantProductsResp = await page.goto('/products');
    expect(tenantProductsResp?.status()).toBe(200);
  });
});
