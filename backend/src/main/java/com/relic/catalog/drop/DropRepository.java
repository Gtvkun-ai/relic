package com.relic.catalog.drop;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DropRepository extends JpaRepository<DropItem, UUID> {
    java.util.List<DropItem> findByProductIdIn(java.util.Collection<UUID> productIds);
    Optional<DropItem> findBySlug(String slug);
    Optional<DropItem> findByProductId(UUID productId);
}

