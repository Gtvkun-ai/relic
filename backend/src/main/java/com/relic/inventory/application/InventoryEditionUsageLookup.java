package com.relic.inventory.application;

import com.relic.catalog.EditionUsageLookup;
import com.relic.inventory.infrastructure.InventoryItemRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Triển khai {@link EditionUsageLookup} từ phía Inventory để Catalog kiểm tra editionSize
 * mà không cần phụ thuộc ngược vào module Inventory.
 */
@Component
@Transactional(readOnly = true)
class InventoryEditionUsageLookup implements EditionUsageLookup {

    private final InventoryItemRepository inventoryRepository;

    InventoryEditionUsageLookup(InventoryItemRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @Override
    public Usage usageOf(UUID productId) {
        return inventoryRepository.findByProductId(productId)
                .map(item -> new Usage(item.getOnHand(), item.getReserved(), 0))
                .orElse(Usage.ZERO);
    }
}
