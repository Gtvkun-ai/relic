package com.relic.catalog.application;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Application service quản trị sản phẩm catalog (tạo, sửa, lưu trữ, kích hoạt lại).
 * Giữ kiểm soát quyền ở tầng service và evict cache storefront khi metadata/trạng thái thay đổi.
 */
@Service
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
public class CatalogAdminService {

    private final ProductRepository products;
    private final ProductCollectionRepository collections;

    public CatalogAdminService(ProductRepository products, ProductCollectionRepository collections) {
        this.products = products;
        this.collections = collections;
    }

    public record ProductAdminView(
            UUID id,
            String slug,
            String name,
            String description,
            BigDecimal price,
            String currency,
            String status,
            String collectionSlug,
            boolean limitedEdition,
            Integer editionSize
    ) {
        public static ProductAdminView from(Product p) {
            return new ProductAdminView(
                    p.getId(),
                    p.getSlug(),
                    p.getName(),
                    p.getDescription(),
                    p.getPrice(),
                    p.getCurrency(),
                    p.getStatus().name(),
                    p.getCollection() == null ? null : p.getCollection().getSlug(),
                    p.isLimitedEdition(),
                    p.getEditionSize()
            );
        }
    }

    @Transactional(readOnly = true)
    public List<ProductAdminView> list() {
        return products.findAllByOrderByCreatedAtDesc().stream()
                .map(ProductAdminView::from)
                .toList();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAdminView create(
            String slug,
            String name,
            String description,
            BigDecimal price,
            String collectionSlug,
            Integer editionSize
    ) {
        ProductCollection collection = collections.findAll().stream()
                .filter(c -> c.isActive() && c.getSlug().equals(collectionSlug))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Collection not found"));
        if (products.existsBySlug(slug.trim())) {
            throw new IllegalArgumentException("Slug already exists");
        }
        var saved = products.save(Product.active(
                slug, name, description, price, "VND", collection, true, editionSize
        ));
        return ProductAdminView.from(saved);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAdminView update(UUID id, String name, String description, BigDecimal price) {
        var product = products.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));
        product.updateDetails(name, description, price);
        return ProductAdminView.from(products.save(product));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAdminView archive(UUID id) {
        var product = products.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));
        product.archive();
        return ProductAdminView.from(products.save(product));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAdminView activate(UUID id) {
        var product = products.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));
        product.activate();
        return ProductAdminView.from(products.save(product));
    }
}
