import { expect, test, type Page } from '@playwright/test';

const NAV_BUDGET_MS = Number(process.env.UI_PERF_NAV_BUDGET_MS ?? 5000);
const TTFB_BUDGET_MS = Number(process.env.UI_PERF_TTFB_BUDGET_MS ?? 2000);
const FCP_BUDGET_MS = Number(process.env.UI_PERF_FCP_BUDGET_MS ?? 3500);
const LCP_BUDGET_MS = Number(process.env.UI_PERF_LCP_BUDGET_MS ?? 4000);
const CLS_BUDGET = Number(process.env.UI_PERF_CLS_BUDGET ?? 0.25);

interface WebVitals {
  ttfb: number;
  domContentLoaded: number;
  loadEventEnd: number;
  fcp: number | null;
  lcp: number | null;
  cls: number;
}

async function installWebVitalsObserver(page: Page): Promise<void> {
  await page.addInitScript(() => {
    (window as unknown as { __webVitals: { lcp: number | null; cls: number } }).__webVitals = {
      lcp: null,
      cls: 0,
    };
    try {
      new PerformanceObserver((list) => {
        const entries = list.getEntries();
        const last = entries[entries.length - 1];
        if (last) {
          (window as unknown as { __webVitals: { lcp: number | null } }).__webVitals.lcp =
            last.startTime;
        }
      }).observe({ type: 'largest-contentful-paint', buffered: true });
    } catch {
      // LCP not supported in this context
    }
    try {
      new PerformanceObserver((list) => {
        for (const entry of list.getEntries() as Array<PerformanceEntry & { value?: number; hadRecentInput?: boolean }>) {
          if (!entry.hadRecentInput && entry.value) {
            (window as unknown as { __webVitals: { cls: number } }).__webVitals.cls += entry.value;
          }
        }
      }).observe({ type: 'layout-shift', buffered: true });
    } catch {
      // CLS not supported in this context
    }
  });
}

const routeContent = {
  '/products': { api: '/api/products', rows: '.card.product', items: 'data' },
  '/cart': { api: '/api/cart', rows: '#customer-details tbody tr', items: 'items' },
  '/orders': { api: '/api/orders', rows: 'tbody tr', items: 'data' },
  '/inventory': { api: '/api/inventory', rows: '.card.inventory', items: 'data' },
} as const;

async function collectWebVitals(page: Page, url: URL, content?: (typeof routeContent)[keyof typeof routeContent]): Promise<WebVitals> {
  const navigation = async () => {
    const response = await page.goto(url.href, { waitUntil: 'load' });
    expect(response?.ok(), `Navigation to ${url.pathname} returned ${response?.status()}`).toBe(true);
    expect(page.url(), `Final URL for ${url.pathname}`).toBe(url.href);
  };

  if (content) {
    const [response] = await Promise.all([
      page.waitForResponse(response => {
        const apiUrl = new URL(response.url());
        return apiUrl.origin === url.origin && apiUrl.pathname === content.api
          && response.request().method() === 'GET';
      }, { timeout: 15_000 }),
      navigation(),
    ]);
    expect(response.ok(), `${content.api} returned ${response.status()}`).toBe(true);
    const payload = await response.json();
    expect(Array.isArray(payload[content.items]), `Expected a list from ${content.api}`).toBe(true);
    await expect(page.locator(content.rows)).toHaveCount(payload[content.items].length);
  } else {
    await navigation();
  }

  // Allow the paint and layout observers to receive entries for the rendered content.
  await page.waitForTimeout(300);
  expect(page.url(), `URL while measuring ${url.pathname}`).toBe(url.href);

  return page.evaluate(() => {
    const nav = performance.getEntriesByType('navigation')[0] as PerformanceNavigationTiming;
    const fcpEntry = performance.getEntriesByName('first-contentful-paint')[0];
    const vitals = (window as unknown as { __webVitals: { lcp: number | null; cls: number } }).__webVitals;
    return {
      ttfb: Math.round(nav.responseStart - nav.requestStart),
      domContentLoaded: Math.round(nav.domContentLoadedEventEnd - nav.startTime),
      loadEventEnd: Math.round(nav.loadEventEnd - nav.startTime),
      fcp: fcpEntry ? Math.round(fcpEntry.startTime) : null,
      lcp: vitals.lcp !== null ? Math.round(vitals.lcp) : null,
      cls: Number(vitals.cls.toFixed(4)),
    };
  });
}

test.describe('RetailStore UI Performance (Core Web Vitals)', () => {
  for (const path of ['/login', '/registration']) {
    test(`${path} meets navigation and Core Web Vitals budgets`, async ({ page, baseURL }, testInfo) => {
      await installWebVitalsObserver(page);
      const vitals = await collectWebVitals(page, new URL(path, baseURL));

      await testInfo.attach(`web-vitals-${path.replaceAll('/', '_') || 'root'}.json`, {
        body: JSON.stringify(vitals, null, 2),
        contentType: 'application/json',
      });

      console.log(`[UI Perf] ${path}:`, vitals);

      expect(vitals.ttfb, `TTFB for ${path}`).toBeLessThan(TTFB_BUDGET_MS);
      expect(vitals.loadEventEnd, `Load time for ${path}`).toBeLessThan(NAV_BUDGET_MS);
      if (vitals.fcp !== null) {
        expect(vitals.fcp, `FCP for ${path}`).toBeLessThan(FCP_BUDGET_MS);
      }
      if (vitals.lcp !== null) {
        expect(vitals.lcp, `LCP for ${path}`).toBeLessThan(LCP_BUDGET_MS);
      }
      expect(vitals.cls, `CLS for ${path}`).toBeLessThanOrEqual(CLS_BUDGET);
    });
  }

  test('authenticated pages meet navigation and Core Web Vitals budgets', async ({ page, baseURL }, testInfo) => {
    const adminUser = process.env.E2E_ADMIN_USER ?? 'retail';
    const adminPass = process.env.E2E_ADMIN_PASS ?? 'demo-throwaway-retail-pass';

    await page.goto('/login');
    await page.getByRole('link', { name: /Login with Keycloak/i }).click();
    await expect(page.locator('#username')).toBeVisible();
    await page.locator('#username').fill(adminUser);
    await page.locator('#password').fill(adminPass);
    await page.locator('#kc-login').click();
    await expect(page).toHaveURL(/\/products$/);
    // Leave the login landing page so its product request cannot satisfy the first measurement.
    await page.goto('about:blank');

    await installWebVitalsObserver(page);
    for (const [path, content] of Object.entries(routeContent)) {
      const vitals = await collectWebVitals(page, new URL(path, baseURL), content);
      await testInfo.attach(`web-vitals-auth-${path.replaceAll('/', '_')}.json`, {
        body: JSON.stringify(vitals, null, 2),
        contentType: 'application/json',
      });
      console.log(`[UI Perf auth] ${path}:`, vitals);
      expect(vitals.ttfb, `TTFB for ${path}`).toBeLessThan(TTFB_BUDGET_MS);
      expect(vitals.loadEventEnd, `Load time for ${path}`).toBeLessThan(NAV_BUDGET_MS);
      if (vitals.fcp !== null) {
        expect(vitals.fcp, `FCP for ${path}`).toBeLessThan(FCP_BUDGET_MS);
      }
      if (vitals.lcp !== null) {
        expect(vitals.lcp, `LCP for ${path}`).toBeLessThan(LCP_BUDGET_MS);
      }
      expect(vitals.cls, `CLS for ${path}`).toBeLessThanOrEqual(CLS_BUDGET);
    }
  });
});
