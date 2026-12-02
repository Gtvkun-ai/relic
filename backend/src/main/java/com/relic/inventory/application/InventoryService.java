package com.relic.inventory.application;

import com.relic.catalog.CatalogProducts;
import com.relic.inventory.InventoryOperationException;
import com.relic.inventory.InventoryOperations;
import com.relic.inventory.InventorySnapshot;
import com.relic.inventory.domain.InventoryItem;
import com.relic.inventory.infrastructure.InventoryItemRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.function.Consumer;

@Service
class InventoryService implements InventoryOperations {

    private final InventoryItemRepository inventoryRepository;
    private final CatalogProducts catalogProducts;

    InventoryService(InventoryItemRepository inventoryRepository, CatalogProducts catalogProducts) {
        this.inventoryRepository = inventoryRepository;
        this.catalogProducts = catalogProducts;
    }

    @Override
    @Transactional
    public InventorySnapshot initializeStock(UUID productId, int onHand) {
        if (onHand < 0) {
            throw InventoryOperationException.invalidInitialStock(productId, onHand);
        }

        var product = catalogProducts.findActiveProduct(productId)
                .orElseThrow(() -> InventoryOperationException.productUnavailable(productId));

        if (product.limitedEdition() && product.editionSize() != null && onHand > product.editionSize()) {
            throw InventoryOperationException.editionLimitExceeded(productId, onHand, product.editionSize());
        }

        if (inventoryRepository.existsByProductId(productId)) {
            throw InventoryOperationException.alreadyInitialized(productId);
        }

        try {
            // Unique(product_id) là hàng rào cuối cùng nếu hai request initialize cùng lúc.
            return snapshot(inventoryRepository.saveAndFlush(InventoryItem.initialize(productId, onHand)));
        } catch (DataIntegrityViolationException duplicateRace) {
            throw InventoryOperationException.alreadyInitialized(productId);
        }
    }

    @Override
    @Transactional
    public InventorySnapshot restock(UUID productId, int quantity) {
        if (quantity <= 0) {
            throw InventoryOperationException.invalidQuantity(productId, quantity);
        }
        var product = catalogProducts.findActiveProduct(productId)
                .orElseThrow(() -> InventoryOperationException.productUnavailable(productId));

        return mutate(productId, item -> {
            long resulting = (long) item.getOnHand() + quantity;
            if (product.limitedEdition() && product.editionSize() != null && resulting > product.editionSize()) {
                throw InventoryOperationException.restockEditionLimitExceeded(
                        productId, (int) Math.min(resulting, Integer.MAX_VALUE), product.editionSize()
                );
            }
            item.restock(quantity);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public InventorySnapshot getStock(UUID productId) {
        return snapshot(load(productId));
    }

    @Override
    @Transactional
    public InventorySnapshot reserve(UUID productId, int quantity) {
        return mutate(productId, item -> item.reserve(quantity));
    }

    @Override
    @Transactional
    public InventorySnapshot release(UUID productId, int quantity) {
        return mutate(productId, item -> item.release(quantity));
    }

    @Override
    @Transactional
    public InventorySnapshot commit(UUID productId, int quantity) {
        return mutate(productId, item -> item.commit(quantity));
    }

    private InventorySnapshot mutate(UUID productId, Consumer<InventoryItem> operation) {
        var item = load(productId);
        operation.accept(item);

        try {
            // flush ngay trong use-case để optimistic-lock exception xuất hiện ở đây,
            // thay vì rơi ra ngoài sau khi method đã return lúc transaction commit.
            return snapshot(inventoryRepository.saveAndFlush(item));
        } catch (OptimisticLockingFailureException staleVersion) {
            throw InventoryOperationException.concurrentUpdate(productId, staleVersion);
        }
    }

    private InventoryItem load(UUID productId) {
        return inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> InventoryOperationException.notFound(productId));
    }

    private InventorySnapshot snapshot(InventoryItem item) {
        return new InventorySnapshot(
                item.getProductId(),
                item.getOnHand(),
                item.getReserved(),
                item.available(),
                item.getVersion()
        );
    }
}
