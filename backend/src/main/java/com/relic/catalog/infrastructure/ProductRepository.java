package com.relic.catalog.infrastructure;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    Optional<Product> findBySlugAndStatus(String slug, ProductStatus status);

    Optional<Product> findByIdAndStatus(UUID id, ProductStatus status);

    @Query("""
            select p
            from Product p
            left join p.collection c
            where p.status = :status
              and (:query is null
                   or lower(p.name) like lower(concat('%', :query, '%'))
                   or lower(p.description) like lower(concat('%', :query, '%')))
              and (:collectionSlug is null or c.slug = :collectionSlug)
              and (:minPrice is null or p.price >= :minPrice)
              and (:maxPrice is null or p.price <= :maxPrice)
            """)
    Page<Product> searchVisible(
            @Param("status") ProductStatus status,
            @Param("query") String query,
            @Param("collectionSlug") String collectionSlug,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            Pageable pageable
    );
}
