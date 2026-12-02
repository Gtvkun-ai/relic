import { expect, type Page } from '@playwright/test'

export const E2E_DEFAULT_PASSWORD = 'RelicE2ePassword!2026'
export const E2E_ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'admin@relic.local'
export const E2E_ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'admin-secret-2026'

export function uniqueEmail(prefix = 'collector'): string {
  const suffix = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
  return `${prefix}.${suffix}@relic-e2e.test`
}

export async function registerCustomer(
  page: Page,
  email: string = uniqueEmail(),
  password: string = E2E_DEFAULT_PASSWORD,
): Promise<{ email: string; password: string }> {
  await page.goto('/#/register')
  await expect(page.getByRole('heading', { name: 'Tạo tài khoản.' })).toBeVisible()

  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Mật khẩu').fill(password)
  await page.getByRole('button', { name: /ĐĂNG KÝ/i }).click()

  await expect(page).toHaveURL(/#\/account$/)
  await expect(page.getByRole('heading', { name: 'Tài khoản của tôi.' })).toBeVisible()
  await expect(page.getByRole('heading', { name: email })).toBeVisible()

  return { email, password }
}

export async function loginWithPassword(
  page: Page,
  email: string,
  password: string,
): Promise<void> {
  await page.goto('/#/login')
  await expect(page.getByRole('heading', { name: 'Đăng nhập RELIC.' })).toBeVisible()

  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Mật khẩu').fill(password)
  await page.getByRole('button', { name: /ĐĂNG NHẬP/i }).click()

  await expect(page).toHaveURL(/#\/account$/)
  await expect(page.getByRole('heading', { name: 'Tài khoản của tôi.' })).toBeVisible()
  await expect(page.getByRole('heading', { name: email })).toBeVisible()
}
