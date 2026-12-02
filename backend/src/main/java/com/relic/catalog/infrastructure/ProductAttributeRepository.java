package com.relic.catalog.infrastructure;

import com.relic.catalog.domain.ProductAttribute;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductAttributeRepository extends JpaRepository<ProductAttribute, UUID> {

    List<ProductAttribute> findByProductIdOrderBySortOrderAscAttrKeyAsc(UUID productId);

    List<ProductAttribute> findByProductIdInOrderBySortOrderAscAttrKeyAsc(Collection<UUID> productIds);

    Optional<ProductAttribute> findByIdAndProductId(UUID id, UUID productId);

    @Query("select coalesce(max(a.sortOrder), -1) from ProductAttribute a where a.productId = :productId")
    int findMaxSortOrderByProductId(@Param("productId") UUID productId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from ProductAttribute a where a.productId = :productId")
    void deleteAllByProductId(@Param("productId") UUID productId);
}
