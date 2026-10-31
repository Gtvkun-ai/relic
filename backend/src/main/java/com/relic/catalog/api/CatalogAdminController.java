package com.relic.catalog.api;

import com.relic.catalog.application.CatalogCacheNames;
import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** API quản lý catalog, giới hạn quyền ở controller và không cho đổi editionSize sau phát hành. */
@RestController
@RequestMapping("/api/v1/admin/products")
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
public class CatalogAdminController {
    private final ProductRepository products;
    private final ProductCollectionRepository collections;
    public CatalogAdminController(ProductRepository products, ProductCollectionRepository collections) {
        this.products = products; this.collections = collections;
    }

    public record CreateProduct(
            @NotBlank @Size(max=140) String slug,
            @NotBlank @Size(max=220) String name,
            @NotBlank @Size(max=1600) String description,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            @NotBlank String collectionSlug,
            @NotNull @Min(1) Integer editionSize) {}
    public record UpdateProduct(
            @NotBlank String name, @NotBlank String description,
            @NotNull @DecimalMin("0.00") BigDecimal price) {}
    public record ProductAdminView(UUID id, String slug, String name, String status, Integer editionSize) {
        static ProductAdminView from(Product p) {
            return new ProductAdminView(p.getId(), p.getSlug(), p.getName(), p.getStatus().name(), p.getEditionSize());
        }
    }

    @GetMapping
    @Transactional(readOnly=true)
    public List<ProductAdminView> list() { return products.findAll().stream().map(ProductAdminView::from).toList(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    @Caching(evict={@CacheEvict(cacheNames=CatalogCacheNames.SEARCH,allEntries=true), @CacheEvict(cacheNames=CatalogCacheNames.PRODUCT,allEntries=true)})
    public ProductAdminView create(@Valid @RequestBody CreateProduct body) {
        ProductCollection collection = collections.findAll().stream()
                .filter(c -> c.isActive() && c.getSlug().equals(body.collectionSlug())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Collection not found"));
        if (products.findAll().stream().anyMatch(p -> p.getSlug().equals(body.slug())))
            throw new IllegalArgumentException("Slug already exists");
        var saved = products.save(Product.active(body.slug(), body.name(), body.description(), body.price(),
                "VND", collection, true, body.editionSize()));
        return ProductAdminView.from(saved);
    }

    @PutMapping("/{id}")
    @Transactional
    @Caching(evict={@CacheEvict(cacheNames=CatalogCacheNames.SEARCH,allEntries=true), @CacheEvict(cacheNames=CatalogCacheNames.PRODUCT,allEntries=true)})
    public ProductAdminView update(@PathVariable UUID id, @Valid @RequestBody UpdateProduct body) {
        var product = products.findById(id).orElseThrow(() -> new IllegalArgumentException("Product not found"));
        product.updateDetails(body.name(), body.description(), body.price());
        return ProductAdminView.from(products.save(product));
    }

    @DeleteMapping("/{id}")
    @Transactional
    @Caching(evict={@CacheEvict(cacheNames=CatalogCacheNames.SEARCH,allEntries=true), @CacheEvict(cacheNames=CatalogCacheNames.PRODUCT,allEntries=true)})
    public ProductAdminView archive(@PathVariable UUID id) {
        var product = products.findById(id).orElseThrow(() -> new IllegalArgumentException("Product not found"));
        product.archive();
        return ProductAdminView.from(products.save(product));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public java.util.Map<String,String> invalid(IllegalArgumentException error) {
        return java.util.Map.of("code","CATALOG_INVALID","message",error.getMessage());
    }
}
