import { expect, test } from '@playwright/test'
import { loginWithPassword, registerCustomer, uniqueEmail } from './helpers'

test.describe('Đăng ký và đăng nhập', () => {
  test('đăng ký tài khoản mới, đăng xuất rồi đăng nhập lại và thấy email + role CUSTOMER', async ({ page }) => {
    const email = uniqueEmail('auth')
    const { password } = await registerCustomer(page, email)

    await expect(page.getByText(/Vai trò:.*CUSTOMER/)).toBeVisible()
    await expect(page.getByText(/Trạng thái:\s*ACTIVE/)).toBeVisible()

    // Đăng xuất rồi kiểm tra luồng đăng nhập bằng tài khoản vừa tạo
    await page.getByRole('button', { name: 'ĐĂNG XUẤT' }).click()
    await expect(page).toHaveURL(/#\/home$/)
    await expect(page.getByRole('banner').getByRole('link', { name: 'Đăng nhập' })).toBeVisible()

    await loginWithPassword(page, email, password)
    await expect(page.getByRole('heading', { name: email })).toBeVisible()
    await expect(page.getByText(/Vai trò:.*CUSTOMER/)).toBeVisible()
  })
})
