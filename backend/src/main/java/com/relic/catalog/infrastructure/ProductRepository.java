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

    // Cùng một khóa cho tạo Drop, checkout và cấp serial; tránh check-then-act đồng thời.
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findLockedById(@Param("id") UUID id);

    // Fetch collection cùng trang sản phẩm, không phát sinh N+1 khi map DTO.
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "collection")
    @Query(value = "select p from Product p where (:status is null or p.status = :status)",
            countQuery = "select count(p) from Product p where (:status is null or p.status = :status)")
    Page<Product> adminPage(@Param("status") ProductStatus status, Pageable pageable);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "collection")
    java.util.List<Product> findAllByOrderByCreatedAtDesc();

    long countByStatus(ProductStatus status);

    Optional<Product> findBySlugAndStatus(String slug, ProductStatus status);

    Optional<Product> findBySlug(String slug);

    boolean existsBySlug(String slug);

    Optional<Product> findByIdAndStatus(UUID id, ProductStatus status);

    // V17: ràng buộc ngân sách, tiền tệ và phiên bản giới hạn ngay tại DB.
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "collection")
    @Query("""
            select p from Product p where p.status = :status and p.currency = 'VND'
              and p.price <= :budget and (:limitedOnly = false or p.limitedEdition = true)
            """)
    java.util.List<Product> findAssistantCandidates(@Param("status") ProductStatus status,
            @Param("budget") BigDecimal budget, @Param("limitedOnly") boolean limitedOnly, Pageable pageable);

    @Query("""
            select p
            from Product p
            left join p.collection c
            where p.status = :status
              and (lower(p.name) like lower(concat('%', coalesce(:query, ''), '%'))
                   or lower(p.description) like lower(concat('%', coalesce(:query, ''), '%')))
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
