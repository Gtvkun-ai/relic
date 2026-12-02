import { expect, test } from '@playwright/test'
import { E2E_ADMIN_EMAIL, E2E_ADMIN_PASSWORD, loginWithPassword } from './helpers'

test.describe('Admin Dashboard', () => {
  test('đăng nhập tài khoản admin bootstrap, vào #/admin và hiển thị Dashboard', async ({ page }) => {
    await loginWithPassword(page, E2E_ADMIN_EMAIL, E2E_ADMIN_PASSWORD)
    await expect(page.getByText(/Vai trò:.*ADMIN/)).toBeVisible()

    await page.getByRole('banner').getByRole('link', { name: 'Quản trị' }).click()
    await expect(page).toHaveURL(/#\/admin$/)
    await expect(page.getByRole('navigation', { name: 'Điều hướng quản trị' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Tổng quan quản trị.' })).toBeVisible()

    const main = page.getByRole('main')
    await expect(main.getByText('DOANH THU ĐÃ XÁC NHẬN', { exact: true })).toBeVisible()
    await expect(main.getByText('SẢN PHẨM ACTIVE', { exact: true })).toBeVisible()
    await expect(main.getByText('NGƯỜI DÙNG', { exact: true })).toBeVisible()
    await expect(main.getByRole('heading', { name: 'Đơn chờ xác nhận mới nhất' })).toBeVisible()
    await expect(main.getByRole('heading', { name: 'Sản phẩm sắp hết / chưa mở kho' })).toBeVisible()
  })
})
