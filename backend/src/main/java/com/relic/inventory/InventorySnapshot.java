package com.relic.inventory;

import java.util.UUID;

/** Read model nhỏ cho trạng thái tồn kho của một product. */
public record InventorySnapshot(
        UUID productId,
        int onHand,
        int reserved,
        int available,
        long version
) {
}
