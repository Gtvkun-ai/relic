/**
 * Ordering sở hữu checkout orchestration, snapshot giao dịch và vòng đời order.
 *
 * <p>Ordering chỉ gọi public contract của Identity, Cart, Catalog và Inventory. Nó không được import
 * entity/repository implementation của các module đó.</p>
 */
@org.springframework.modulith.ApplicationModule(
        displayName = "Ordering",
        allowedDependencies = {"reporting", "identity", "cart", "catalog", "inventory"}
)
package com.relic.ordering;
