import { expect, test } from '@playwright/test'
import { registerCustomer, uniqueEmail } from './helpers'

test.describe('Collector Assistant', () => {
  test('đăng nhập, nhập sở thích ở trang chủ và nhận gợi ý ở chế độ AI hoặc FILTER', async ({ page }) => {
    await registerCustomer(page, uniqueEmail('assistant'))

    await page.goto('/#/home')
    await expect(page.getByRole('heading', { name: 'Cố vấn sưu tầm riêng.' })).toBeVisible()

    await page.getByLabel('Bạn thích vật phẩm phong cách nào?').fill('vật phẩm trưng bày figure hoặc poster nghệ thuật')
    await page.getByRole('button', { name: 'GỢI Ý SẢN PHẨM' }).click()

    await expect(
      page.getByText(/Gợi ý theo sở thích bằng Spring AI\.|Đang dùng bộ lọc Catalog \(AI chưa khả dụng\)\./),
    ).toBeVisible({ timeout: 25_000 })

    await expect(page.getByText('Chưa tải được gợi ý.')).toHaveCount(0)
    await expect(page.getByText(/Giá tại thời điểm truy vấn\./)).toBeVisible()
  })
})
