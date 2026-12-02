package com.relic.inventory;

import java.util.UUID;

/**
 * Public use-case contract của Inventory.
 *
 * <p>Cart/Ordering ở các phase sau chỉ nên gọi interface này (hoặc domain event),
 * không được import InventoryItemRepository.</p>
 */
public interface InventoryOperations {

    InventorySnapshot initializeStock(UUID productId, int onHand);

    InventorySnapshot restock(UUID productId, int quantity);

    InventorySnapshot getStock(UUID productId);

    InventorySnapshot reserve(UUID productId, int quantity);

    InventorySnapshot release(UUID productId, int quantity);

    InventorySnapshot commit(UUID productId, int quantity);
}
