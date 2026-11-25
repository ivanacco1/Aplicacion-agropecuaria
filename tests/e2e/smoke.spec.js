import { test, expect } from '@playwright/test';

test.describe('AgroStock Ganadero E2E Smoke', () => {
  test('carga la aplicación y muestra el layout principal o login', async ({ page }) => {
    await page.goto('/');
    await expect(page).toHaveTitle(/AgroStock/i);

    const hasSidebarOrLogin = await page.locator('#desktopSidebar, #loginModal').first().isVisible();
    expect(hasSidebarOrLogin).toBeTruthy();
  });

  test('el endpoint /actuator/health responde UP', async ({ request }) => {
    const res = await request.get('/actuator/health');
    expect(res.ok()).toBeTruthy();
    const json = await res.json();
    expect(json.status).toBe('UP');
  });
});
