import { expect, test } from '@playwright/test'
import { registerCustomer, uniqueEmail } from './helpers'

test.describe('Giỏ hàng và Checkout', () => {
  test('đăng nhập, thêm sản phẩm vào giỏ, kiểm tra giỏ hàng và checkout tới trang thanh toán', async ({ page }) => {
    await registerCustomer(page, uniqueEmail('buyer'))

    await page.goto('/#/catalog')
    await expect(page.getByRole('heading', { name: 'Kho lưu trữ vật phẩm.' })).toBeVisible()

    // Chọn sản phẩm đầu tiên đang còn hàng (nút SỞ HỮU ↗ khả dụng sau khi đồng bộ kho)
    const availableCard = page
      .getByRole('article')
      .filter({ has: page.getByRole('button', { name: /SỞ HỮU ↗/ }) })
      .first()
    await expect(availableCard).toBeVisible()

    const productName = (await availableCard.getByRole('heading', { level: 3 }).innerText()).trim()
    await availableCard.getByRole('button', { name: /SỞ HỮU ↗/ }).click()

    await expect(page.getByRole('status')).toContainText(`Đã thêm ${productName} vào giỏ.`)
    const cartLink = page.getByRole('banner').getByRole('link', { name: /Giỏ\s*1/ })
    await expect(cartLink).toBeVisible()

    // Vào giỏ hàng và kiểm tra item
    await cartLink.click()
    await expect(page).toHaveURL(/#\/cart$/)
    await expect(page.getByRole('heading', { name: 'Giỏ hàng.' })).toBeVisible()
    await expect(page.getByRole('heading', { level: 3, name: productName })).toBeVisible()
    await expect(page.getByText('TẠM TÍNH')).toBeVisible()

    // Checkout tạo đơn hàng và sang trang thanh toán
    await page.getByRole('button', { name: /TIẾP TỤC ĐẶT HÀNG/ }).click()
    await expect(page).toHaveURL(/#\/checkout$/)
    await expect(page.getByRole('heading', { name: 'Hoàn tất thanh toán.' })).toBeVisible()

    const paymentMethods = page.getByRole('group', { name: 'Chọn phương thức thanh toán' })
    await expect(paymentMethods.getByRole('button', { name: 'Chuyển khoản VietQR' })).toBeVisible()
    await expect(paymentMethods.getByRole('button', { name: 'VNPay Sandbox' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Chuyển khoản bằng mã QR' })).toBeVisible()

    // Hủy đơn thử nghiệm sau khi đã xác minh checkout để trả lại tồn kho giới hạn
    await page.goto('/#/orders')
    await expect(page.getByRole('heading', { name: 'Đơn hàng của tôi.' })).toBeVisible()
    await page.getByRole('link', { name: /CHI TIẾT/ }).first().click()
    await expect(page).toHaveURL(/#\/order\/.+/)
    await expect(page.getByRole('heading', { name: 'Chi tiết đơn hàng.' })).toBeVisible()
    await page.getByRole('button', { name: 'HỦY ĐƠN HÀNG' }).click()
    await expect(page.getByRole('status')).toContainText('Đơn hàng đã được hủy.')
  })
})
