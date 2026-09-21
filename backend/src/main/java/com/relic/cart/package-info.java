/**
 * Cart quản lý ý định mua tạm thời của CUSTOMER.
 *
 * <p>Cart phụ thuộc Identity để lấy owner hiện tại và Catalog để lấy snapshot sản phẩm.
 * Cart cố ý KHÔNG reserve Inventory: thêm vào giỏ không đồng nghĩa giữ hàng.</p>
 */
@org.springframework.modulith.ApplicationModule(
        displayName = "Cart",
        allowedDependencies = {"identity", "catalog"}
)
package com.relic.cart;
