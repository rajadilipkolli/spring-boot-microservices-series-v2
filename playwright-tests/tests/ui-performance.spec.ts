import { expect, test } from '@playwright/test';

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

async function collectWebVitals(page: import('@playwright/test').Page, path: string): Promise<WebVitals> {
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

  await page.goto(path, { waitUntil: 'load' });
  await page.waitForTimeout(300);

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
    test(`${path} meets navigation and Core Web Vitals budgets`, async ({ page }, testInfo) => {
      const vitals = await collectWebVitals(page, path);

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

  test('authenticated pages meet navigation and Core Web Vitals budgets', async ({ page }, testInfo) => {
    const adminUser = process.env.E2E_ADMIN_USER ?? 'retail';
    const adminPass = process.env.E2E_ADMIN_PASS ?? 'demo-throwaway-retail-pass';

    await page.goto('/login');
    await page.getByRole('link', { name: /Login with Keycloak/i }).click();
    await expect(page.locator('#username')).toBeVisible();
    await page.locator('#username').fill(adminUser);
    await page.locator('#password').fill(adminPass);
    await page.locator('#kc-login').click();
    await expect(page).toHaveURL(/\/products$/);

    for (const path of ['/products', '/cart', '/orders', '/inventory']) {
      const vitals = await collectWebVitals(page, path);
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
