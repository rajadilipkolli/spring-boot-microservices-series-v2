import { expect, test } from '@playwright/test';

const ADMIN_USER = process.env.E2E_ADMIN_USER || 'retail';
const ADMIN_PASS = process.env.E2E_ADMIN_PASS || 'demo-throwaway-retail-pass';

async function ensureAdminCustomer() {
  const issuer = process.env.E2E_KEYCLOAK_ISSUER || 'http://localhost:9191/realms/retailstore';
  const customers = new URL(
      '/payment-service/api/customers',
      process.env.E2E_GATEWAY_URL || 'http://localhost:8765',
  ).href;
  // Keep the fixture's client secret and API token out of Playwright traces.
  const tokenResponse = await fetch(`${issuer}/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'password',
      client_id: 'retailstore-webapp',
      client_secret: process.env.OAUTH2_CLIENT_SECRET || 'demo-throwaway-oauth-secret',
      username: ADMIN_USER,
      password: ADMIN_PASS,
      scope: 'openid email',
    }),
  });
  expect(tokenResponse.ok, 'get a token for the admin fixture').toBe(true);
  const { access_token } = await tokenResponse.json();
  const headers = { Authorization: `Bearer ${access_token}` };
  const profile = await fetch(`${issuer}/protocol/openid-connect/userinfo`, { headers });
  expect(profile.ok, 'get the admin fixture profile').toBe(true);
  const { email, tenant_id: tenantId } = await profile.json();
  expect(tenantId, 'admin fixture has an assigned tenant').toBeTruthy();

  const existing = await fetch(`${customers}/name/${encodeURIComponent(ADMIN_USER)}`, { headers });
  if (existing.ok) return tenantId;
  expect(existing.status, 'check for a customer in the admin tenant').toBe(404);
  const created = await fetch(customers, {
    method: 'POST',
    headers: { ...headers, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      name: ADMIN_USER,
      email,
      phone: '1234567890',
      addressLine1: '100 Main St',
      city: 'Austin',
      state: 'TX',
      zipCode: '78701',
      country: 'USA',
      amountAvailable: 5000,
    }),
  });
  expect(created.status, 'create the customer in the admin tenant').toBe(201);
  return tenantId;
}

async function loginWithKeycloak(page: import('@playwright/test').Page, username: string, password: string) {
  await page.goto('/login');
  await page.getByRole('link', { name: /Login with Keycloak/i }).click();
  await expect(page.locator('#username')).toBeVisible();
  await expect(page.locator('#password')).toBeVisible();
  await expect(page.locator('#kc-login')).toBeVisible();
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

  test('protected routes redirect unauthenticated users to login', async ({ page }) => {
    for (const path of ['/orders', '/cart', '/inventory', '/admin/tenants', '/admin/tenants/reassign']) {
      await page.goto(path);
      await expect(page, `${path} should redirect to /login`).toHaveURL(/\/login$/);
    }
  });

  test('invalid Keycloak credentials show an error and deny access', async ({ page }) => {
    await page.goto('/login');
    await page.getByRole('link', { name: /Login with Keycloak/i }).click();
    await expect(page.locator('#username')).toBeVisible();
    await page.locator('#username').fill(ADMIN_USER);
    await page.locator('#password').fill('definitely-wrong-password');
    await page.locator('#kc-login').click();
    await expect(page.locator('#input-error, .alert-error, .pf-m-error').first()).toBeVisible();
    await expect(page).not.toHaveURL(/\/products/);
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

    // Wait for registration.js to finish redirecting to /login before navigating again;
    // otherwise loginWithKeycloak's page.goto('/login') aborts the in-flight redirect.
    await page.waitForURL('**/login?registrationSuccess=true');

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

  test('treats comma product codes literally and rejects concurrent duplicates', async ({ page }) => {
    await loginWithKeycloak(page, ADMIN_USER, ADMIN_PASS);
    await page.waitForLoadState('domcontentloaded');
    const suffix = Date.now().toString(36);
    const first = `PWA-${suffix}`;
    const second = `PWB-${suffix}`;
    const commaCode = `${first},${second}`;

    const create = (code: string) => page.evaluate(async productCode => {
      // Exercise the server endpoint directly, bypassing the form’s existence check.
      const { retailUI } = window as unknown as { retailUI: { apiFetch: typeof fetch } };
      const response = await retailUI.apiFetch('/api/products', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ productCode, productName: 'Comma fixture', description: 'E2E fixture', price: '10.00' }),
      });
      return response.status;
    }, code);
    const exists = async (code: string) => {
      const response = await page.request.get('/api/products/exists', { params: { productCode: code } });
      expect(response.status()).toBe(200);
      return (await response.json()).exists;
    };

    expect(await create(first)).toBe(200);
    expect(await create(second)).toBe(200);
    expect(await exists(commaCode)).toBe(false);
    expect(await create(commaCode)).toBe(200);

    const isolatedCode = `PWC-${suffix},PWD-${suffix}`;
    const statuses = await Promise.all([create(isolatedCode), create(isolatedCode.toLowerCase())]);
    expect(statuses.sort()).toEqual([200, 409]);
    expect(await exists(isolatedCode)).toBe(true);
  });

  test('admin onboarding, product creation, cart/orders, and bulk tenant reassignment', async ({ page }) => {
    const suffix = Date.now().toString().slice(-6);
    const tenantUser = `pwadmin${suffix}`;
    const productCode = `PW-${suffix}`;

    // The gateway writes customer data under the tenant in the admin's token.
    const tenantId = await ensureAdminCustomer();
    const reassignmentTenant = tenantId === 'default' ? 'retail' : 'default';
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

    // Duplicate Product Code -> blocked by UI pre-check before POST /api/products
    await page.locator('#productCode').fill(productCode);
    await page.locator('#productName').fill(`PW Product Duplicate ${suffix}`);
    await page.locator('#price').fill('49.99');
    await page.locator('#description').fill('Duplicate productCode validation check');
    const existsPromise = page.waitForResponse(
        (resp) => {
          const url = new URL(resp.url());
          return url.pathname === '/api/products/exists'
            && url.searchParams.get('productCode') === productCode
            && resp.request().method() === 'GET';
        },
    );
    await page.locator('#createProductBtn').click();
    const existsResp = await existsPromise;
    expect(existsResp.status()).toBe(200);
    const existsBody = await existsResp.json();
    expect(existsBody.exists).toBe(true);
    await expect(page.locator('#createProductAlert')).toContainText(
        `Product with code '${productCode}' already exists.`,
    );

    // Reassign Tenant (Search + Select All + Bulk Update)
    await page.goto('/admin/tenants/reassign');
    await page.locator('#userSearchQuery').fill(tenantUser);

    const searchPromise = page.waitForResponse(
        (resp) => {
          const url = new URL(resp.url());
          return url.pathname === '/api/admin/tenants/users'
              && url.searchParams.get('query') === tenantUser
              && resp.request().method() === 'GET';
        },
    );
    await page.locator('#searchUsersBtn').click();
    const searchResp = await searchPromise;
    expect(searchResp.status()).toBe(200);

    const userCheckbox = page.getByRole('checkbox', { name: `Select ${tenantUser}`, exact: true });
    await expect(page.locator('.user-select-checkbox')).toHaveCount(1);
    await expect(userCheckbox).toBeVisible();
    await page.getByRole('checkbox', { name: 'Select all users' }).check();
    await expect(userCheckbox).toBeChecked();
    await page.getByRole('radio', { name: reassignmentTenant, exact: true }).check();

    const bulkPromise = page.waitForResponse(
        (resp) => resp.url().endsWith('/api/admin/tenants/users') && resp.request().method() === 'PUT',
    );
    await page.locator('#reassignUsersBtn').click();
    const bulkResp = await bulkPromise;
    expect(bulkResp.status()).toBe(200);
    const userRow = page.getByRole('row').filter({ has: page.getByRole('cell', { name: tenantUser, exact: true }) });
    await expect(userRow.getByRole('cell', { name: reassignmentTenant, exact: true })).toBeVisible();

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

    // Wait for the app to finish navigating to the order detail page before
    // initiating a new navigation; otherwise page.goto aborts the in-flight redirect.
    await page.waitForURL(/\/orders\/.+/);

    const ordersListPromise = page.waitForResponse(
        (resp) => new URL(resp.url()).pathname === '/api/orders' && resp.request().method() === 'GET',
    );
    await page.goto('/orders');
    const ordersListResp = await ordersListPromise;
    expect(ordersListResp.status()).toBe(200);
    const ordersBody = await ordersListResp.json();
    expect(ordersBody.totalElements).toBeGreaterThan(0);

    // Re-login as the reassigned user and verify the admin SSO session was ended.
    await test.step('logout and re-login as reassigned user', async () => {
      // Wait for the OIDC logout redirect chain (webapp -> Keycloak end_session -> / -> /login)
      // to finish before navigating again; otherwise loginWithKeycloak's page.goto('/login')
      // aborts the logout request before Keycloak clears the SSO session cookie.
      const [logoutResponse] = await Promise.all([
        page.waitForResponse((response) =>
          new URL(response.url()).pathname === '/logout' && response.request().method() === 'POST',
        ),
        page.getByRole('button', { name: /Logout/i }).click(),
      ]);
      expect([302, 303], 'webapp logout redirects to Keycloak').toContain(logoutResponse.status());
      await expect(page).toHaveURL(/\/login$/);
      await loginWithKeycloak(page, tenantUser, 'Password@123');
      const tenantProductsResp = await page.goto('/products');
      expect(tenantProductsResp?.status()).toBe(200);
      await expect(page.getByRole('link', { name: 'Tenants', exact: true })).toHaveCount(0);
      await expect(page.getByRole('link', { name: 'Reassign Tenant', exact: true })).toHaveCount(0);
      const adminTenantsResp = await page.goto('/admin/tenants');
      expect(adminTenantsResp?.status()).toBe(403);
    });
  });
});
