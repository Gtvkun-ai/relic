package com.relic.inventory.infrastructure;

import com.relic.inventory.domain.InventoryItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, UUID> {

    Optional<InventoryItem> findByProductId(UUID productId);

    java.util.List<InventoryItem> findByProductIdIn(java.util.Collection<UUID> ids);

    boolean existsByProductId(UUID productId);
}
