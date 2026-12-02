package com.relic.catalog.infrastructure;

import com.relic.catalog.domain.ProductCollection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductCollectionRepository extends JpaRepository<ProductCollection, UUID> {

    List<ProductCollection> findAllByActiveTrueOrderByNameAsc();

    List<ProductCollection> findAllByOrderByNameAsc();

    Optional<ProductCollection> findBySlug(String slug);

    boolean existsBySlug(String slug);
}
