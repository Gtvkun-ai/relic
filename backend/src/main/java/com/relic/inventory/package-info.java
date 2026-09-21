/**
 * Inventory chịu trách nhiệm tồn kho, reservation và chống oversell.
 *
 * <p>Inventory được phép gọi public API của Catalog để xác nhận product còn active
 * và đọc giới hạn edition. Nó không được import entity/repository nội bộ của Catalog.</p>
 */
@org.springframework.modulith.ApplicationModule(
        displayName = "Inventory",
        allowedDependencies = "catalog"
)
package com.relic.inventory;
