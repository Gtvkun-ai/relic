import { expect, test } from '@playwright/test'

test.describe('Trang chủ và Catalog', () => {
  test('mở trang chủ, thấy sản phẩm và đi vào trang chi tiết sản phẩm', async ({ page }) => {
    await page.goto('/#/home')

    await expect(page.getByRole('heading', { name: 'Tuyển chọn từ Kho lưu trữ.' })).toBeVisible()

    const firstHomeProduct = page.getByRole('article').first()
    await expect(firstHomeProduct).toBeVisible()

    // Chuyển sang Catalog để kiểm tra danh sách đầy đủ và mở chi tiết sản phẩm
    await page.getByRole('navigation', { name: 'Điều hướng chính' }).getByRole('link', { name: 'Sản phẩm' }).click()
    await expect(page).toHaveURL(/#\/catalog$/)
    await expect(page.getByRole('heading', { name: 'Kho lưu trữ vật phẩm.' })).toBeVisible()
    await expect(page.getByRole('textbox', { name: 'Tìm sản phẩm' })).toBeVisible()

    const firstCatalogProduct = page.getByRole('article').first()
    await expect(firstCatalogProduct).toBeVisible()

    const productLink = firstCatalogProduct.getByRole('heading', { level: 3 }).getByRole('link')
    const productName = (await productLink.innerText()).trim()
    expect(productName.length).toBeGreaterThan(0)

    await productLink.click()

    await expect(page).toHaveURL(/#\/product\/.+/)
    await expect(page.getByRole('link', { name: /QUAY LẠI KHO LƯU TRỮ/i })).toBeVisible()
    await expect(page.getByRole('heading', { level: 2, name: productName })).toBeVisible()
    await expect(page.getByText('GIÁ SỞ HỮU CHÍNH THỨC')).toBeVisible()
  })
})
