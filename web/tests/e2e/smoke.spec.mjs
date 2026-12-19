// Playwright E2E smoke test template for DGS ZME PTW Web (Item 45)
// Run in CI or locally after installing Playwright:
//   npm install -D @playwright/test && npx playwright install chromium
//   npx playwright test web/tests/e2e/smoke.spec.mjs

import { test, expect } from '@playwright/test';

const BASE_URL = process.env.PTW_WEB_URL || 'http://127.0.0.1:4173';

test.describe('DGS ZME PTW Web Smoke', () => {
  test('loads plant app, toggles AR/EN RTL/LTR, and opens zone deep link', async ({ page }) => {
    await page.goto(BASE_URL);
    await expect(page.locator('#loading-overlay')).toHaveClass(/hidden/, { timeout: 15000 });
    await expect(page.locator('#topbar-title-ar')).toBeVisible();

    // Switch language Arabic -> English
    await page.locator('#lang-switch-btn').click();
    await expect(page.locator('html')).toHaveAttribute('dir', 'ltr');

    // Deep link to Zone 12
    await page.goto(`${BASE_URL}/#/zone/12`);
    await expect(page.locator('#detail-modal')).not.toHaveClass(/hidden/, { timeout: 10000 });
  });
});
