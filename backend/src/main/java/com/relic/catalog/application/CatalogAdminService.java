package com.relic.catalog.application;

import com.relic.catalog.EditionUsageLookup;
import com.relic.catalog.certificate.CertificateRepository;
import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductAttribute;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.domain.ProductImage;
import com.relic.catalog.infrastructure.ProductAttributeRepository;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductImageRepository;
import com.relic.catalog.infrastructure.ProductImageStorage;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Application service quản trị sản phẩm, ảnh gallery, thuộc tính động và bộ sưu tập của Catalog.
 * Giữ kiểm soát quyền ở tầng service và evict cache storefront khi metadata/ảnh/thuộc tính/collection thay đổi.
 */
@Service
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
public class CatalogAdminService {

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private final ProductRepository products;
    private final ProductCollectionRepository collections;
    private final ProductImageRepository images;
    private final ProductAttributeRepository attributes;
    private final CertificateRepository certificates;
    private final ProductImageStorage imageStorage;
    private final ObjectProvider<EditionUsageLookup> editionUsageLookups;

    public CatalogAdminService(
            ProductRepository products,
            ProductCollectionRepository collections,
            ProductImageRepository images,
            ProductAttributeRepository attributes,
            CertificateRepository certificates,
            ProductImageStorage imageStorage,
            ObjectProvider<EditionUsageLookup> editionUsageLookups
    ) {
        this.products = products;
        this.collections = collections;
        this.images = images;
        this.attributes = attributes;
        this.certificates = certificates;
        this.imageStorage = imageStorage;
        this.editionUsageLookups = editionUsageLookups;
    }

    public record ProductImageView(
            UUID id,
            String imageUrl,
            int sortOrder,
            boolean primary,
            Instant createdAt
    ) {
        public static ProductImageView from(ProductImage image) {
            return new ProductImageView(
                    image.getId(),
                    image.getImageUrl(),
                    image.getSortOrder(),
                    image.isPrimary(),
                    image.getCreatedAt()
            );
        }
    }

    public record ProductAttributeView(
            UUID id,
            String key,
            String value,
            int sortOrder
    ) {
        public static ProductAttributeView from(ProductAttribute attribute) {
            return new ProductAttributeView(
                    attribute.getId(),
                    attribute.getAttrKey(),
                    attribute.getAttrValue(),
                    attribute.getSortOrder()
            );
        }
    }

    public record AttributeInput(String key, String value, Integer sortOrder) {}

    public record CollectionAdminView(
            UUID id,
            String slug,
            String name,
            String description,
            boolean active
    ) {
        public static CollectionAdminView from(ProductCollection c) {
            return new CollectionAdminView(
                    c.getId(),
                    c.getSlug(),
                    c.getName(),
                    c.getDescription(),
                    c.isActive()
            );
        }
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
            Integer editionSize,
            String primaryImageUrl,
            List<ProductImageView> images,
            List<ProductAttributeView> attributes,
            String story
    ) {
        public static ProductAdminView from(
                Product p,
                List<ProductImage> productImages,
                List<ProductAttribute> productAttributes
        ) {
            List<ProductImageView> imageViews = productImages == null ? List.of()
                    : productImages.stream().map(ProductImageView::from).toList();
            String primaryUrl = imageViews.isEmpty() ? null : imageViews.getFirst().imageUrl();
            List<ProductAttributeView> attrViews = productAttributes == null ? List.of()
                    : productAttributes.stream().map(ProductAttributeView::from).toList();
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
                    p.getEditionSize(),
                    primaryUrl,
                    imageViews,
                    attrViews,
                    p.getStory()
            );
        }
    }

    @Transactional(readOnly = true)
    public List<ProductAdminView> list() {
        var allProducts = products.findAllByOrderByCreatedAtDesc();
        if (allProducts.isEmpty()) {
            return List.of();
        }
        var ids = allProducts.stream().map(Product::getId).toList();
        Map<UUID, List<ProductImage>> imagesByProduct = new LinkedHashMap<>();
        for (ProductImage img : images.findByProductIdInOrderByPrimaryDescSortOrderAscCreatedAtAsc(ids)) {
            imagesByProduct.computeIfAbsent(img.getProductId(), ignored -> new ArrayList<>()).add(img);
        }
        Map<UUID, List<ProductAttribute>> attrsByProduct = new LinkedHashMap<>();
        for (ProductAttribute attr : attributes.findByProductIdInOrderBySortOrderAscAttrKeyAsc(ids)) {
            attrsByProduct.computeIfAbsent(attr.getProductId(), ignored -> new ArrayList<>()).add(attr);
        }
        return allProducts.stream()
                .map(p -> ProductAdminView.from(
                        p,
                        imagesByProduct.getOrDefault(p.getId(), List.of()),
                        attrsByProduct.getOrDefault(p.getId(), List.of())
                ))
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
            Integer editionSize,
            List<AttributeInput> attributeInputs,
            String story
    ) {
        ProductCollection collection = requireActiveCollection(collectionSlug);
        String trimmedSlug = slug == null ? "" : slug.trim();
        if (products.existsBySlug(trimmedSlug)) {
            throw new IllegalArgumentException("Slug already exists");
        }
        var saved = products.save(Product.active(
                trimmedSlug, name, description, price, "VND", collection, true, editionSize, story
        ));
        List<ProductAttribute> savedAttrs = replaceAttributesInternal(saved.getId(), attributeInputs);
        return ProductAdminView.from(saved, List.of(), savedAttrs);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAdminView update(
            UUID id,
            String name,
            String description,
            BigDecimal price,
            String collectionSlug,
            Integer editionSize,
            List<AttributeInput> attributeInputs,
            String story
    ) {
        var product = products.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));
        product.updateDetails(name, description, price);
        product.updateStory(story);

        if (collectionSlug != null && !collectionSlug.isBlank()) {
            product.updateCollection(requireActiveCollection(collectionSlug.trim()));
        }

        if (editionSize != null) {
            validateEditionSizeUpdate(product, editionSize);
            product.updateEditionSize(editionSize);
        }

        var saved = products.save(product);
        List<ProductAttribute> productAttrs = attributeInputs != null
                ? replaceAttributesInternal(saved.getId(), attributeInputs)
                : attributes.findByProductIdOrderBySortOrderAscAttrKeyAsc(saved.getId());
        List<ProductImage> productImages = images.findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(saved.getId());
        return ProductAdminView.from(saved, productImages, productAttrs);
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
        var saved = products.save(product);
        return toAdminView(saved);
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
        var saved = products.save(product);
        return toAdminView(saved);
    }

    /* ================================================================
       NHÓM 1 — QUẢN LÝ ẢNH SẢN PHẨM (Upload / Xóa / Đặt ảnh chính)
       ================================================================ */

    @Transactional(readOnly = true)
    public List<ProductImageView> listImages(UUID productId) {
        requireProduct(productId);
        return images.findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(productId).stream()
                .map(ProductImageView::from)
                .toList();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductImageView uploadImage(UUID productId, MultipartFile file, boolean primary) {
        requireProduct(productId);
        String imageUrl = imageStorage.store(file);
        try {
            long existingCount = images.countByProductId(productId);
            boolean makePrimary = primary || existingCount == 0;
            if (makePrimary && existingCount > 0) {
                images.clearPrimaryForProduct(productId);
            }
            int nextOrder = images.findMaxSortOrderByProductId(productId) + 1;
            var saved = images.saveAndFlush(ProductImage.create(productId, imageUrl, nextOrder, makePrimary));
            return ProductImageView.from(saved);
        } catch (RuntimeException ex) {
            imageStorage.deleteIfManaged(imageUrl);
            throw ex;
        }
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductImageView setPrimaryImage(UUID productId, UUID imageId) {
        requireProduct(productId);
        var existing = images.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new IllegalArgumentException("Product image not found"));
        if (existing.isPrimary()) {
            return ProductImageView.from(existing);
        }
        images.clearPrimaryForProduct(productId);
        var reloaded = images.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new IllegalArgumentException("Product image not found"));
        reloaded.markPrimary();
        return ProductImageView.from(images.saveAndFlush(reloaded));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public List<ProductImageView> deleteImage(UUID productId, UUID imageId) {
        requireProduct(productId);
        var image = images.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new IllegalArgumentException("Product image not found"));
        boolean wasPrimary = image.isPrimary();
        String urlToDelete = image.getImageUrl();

        images.delete(image);
        images.flush();

        var remaining = images.findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(productId);
        if (wasPrimary && !remaining.isEmpty()) {
            remaining.getFirst().markPrimary();
            images.saveAndFlush(remaining.getFirst());
        }

        imageStorage.deleteIfManaged(urlToDelete);
        return remaining.stream().map(ProductImageView::from).toList();
    }

    /* ================================================================
       NHÓM 2 — QUẢN LÝ THUỘC TÍNH ĐỘNG (Product Specifications)
       ================================================================ */

    @Transactional(readOnly = true)
    public List<ProductAttributeView> listAttributes(UUID productId) {
        requireProduct(productId);
        return attributes.findByProductIdOrderBySortOrderAscAttrKeyAsc(productId).stream()
                .map(ProductAttributeView::from)
                .toList();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAttributeView addAttribute(UUID productId, String key, String value, Integer sortOrder) {
        requireProduct(productId);
        int order = sortOrder != null ? sortOrder : attributes.findMaxSortOrderByProductId(productId) + 1;
        var saved = attributes.saveAndFlush(ProductAttribute.create(productId, key, value, order));
        return ProductAttributeView.from(saved);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public ProductAttributeView updateAttribute(
            UUID productId,
            UUID attributeId,
            String key,
            String value,
            Integer sortOrder
    ) {
        requireProduct(productId);
        var existing = attributes.findByIdAndProductId(attributeId, productId)
                .orElseThrow(() -> new IllegalArgumentException("Product attribute not found"));
        int order = sortOrder != null ? sortOrder : existing.getSortOrder();
        existing.update(key, value, order);
        return ProductAttributeView.from(attributes.saveAndFlush(existing));
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public List<ProductAttributeView> deleteAttribute(UUID productId, UUID attributeId) {
        requireProduct(productId);
        var existing = attributes.findByIdAndProductId(attributeId, productId)
                .orElseThrow(() -> new IllegalArgumentException("Product attribute not found"));
        attributes.delete(existing);
        attributes.flush();
        return attributes.findByProductIdOrderBySortOrderAscAttrKeyAsc(productId).stream()
                .map(ProductAttributeView::from)
                .toList();
    }

    /* ================================================================
       NHÓM 3 — QUẢN LÝ BỘ SƯU TẬP / LOẠI HÀNG (Collections CRUD)
       ================================================================ */

    @Transactional(readOnly = true)
    public List<CollectionAdminView> listCollections() {
        return collections.findAllByOrderByNameAsc().stream()
                .map(CollectionAdminView::from)
                .toList();
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.COLLECTIONS, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public CollectionAdminView createCollection(String slug, String name, String description) {
        String normalizedSlug = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        if (!SLUG_PATTERN.matcher(normalizedSlug).matches()) {
            throw new IllegalArgumentException("Slug bộ sưu tập chỉ gồm chữ thường, số và dấu gạch ngang");
        }
        if (collections.existsBySlug(normalizedSlug)) {
            throw new IllegalArgumentException("Slug bộ sưu tập đã tồn tại");
        }
        String cleanDesc = description == null || description.isBlank() ? null : description.trim();
        var saved = collections.saveAndFlush(ProductCollection.active(normalizedSlug, name, cleanDesc));
        return CollectionAdminView.from(saved);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = CatalogCacheNames.COLLECTIONS, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.SEARCH, allEntries = true),
            @CacheEvict(cacheNames = CatalogCacheNames.PRODUCT, allEntries = true)
    })
    public CollectionAdminView updateCollection(UUID id, String name, String description, Boolean active) {
        var collection = collections.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Collection not found"));
        String cleanDesc = description == null || description.isBlank() ? null : description.trim();
        collection.updateDetails(name, cleanDesc);
        if (active != null) {
            if (active) {
                collection.activate();
            } else {
                collection.deactivate();
            }
        }
        return CollectionAdminView.from(collections.saveAndFlush(collection));
    }

    /* ================================================================
       Helpers
       ================================================================ */

    private Product requireProduct(UUID productId) {
        return products.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));
    }

    private ProductCollection requireActiveCollection(String collectionSlug) {
        return collections.findBySlug(collectionSlug)
                .filter(ProductCollection::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Collection not found"));
    }

    private void validateEditionSizeUpdate(Product product, Integer newEditionSize) {
        if (!product.isLimitedEdition()) {
            return;
        }
        if (newEditionSize <= 0) {
            throw new IllegalArgumentException("editionSize must be > 0");
        }
        int totalOnHand = 0;
        int totalReserved = 0;
        int totalSold = 0;
        for (EditionUsageLookup lookup : editionUsageLookups) {
            var usage = lookup.usageOf(product.getId());
            if (usage != null) {
                totalOnHand += Math.max(0, usage.onHand());
                totalReserved += Math.max(0, usage.reserved());
                totalSold += Math.max(0, usage.sold());
            }
        }
        int issuedCertificates = certificates.findByProductId(product.getId()).size();
        int committedAndReserved = totalSold + totalReserved;
        int minimumRequired = Math.max(Math.max(committedAndReserved, totalOnHand), issuedCertificates);
        if (newEditionSize < minimumRequired) {
            throw new IllegalArgumentException(
                    "Không thể đặt số lượng phát hành (" + newEditionSize
                            + ") nhỏ hơn số lượng đã sử dụng tối thiểu (" + minimumRequired
                            + ": tồn kho " + totalOnHand
                            + ", đang giữ chỗ " + totalReserved
                            + ", đã bán " + totalSold
                            + (issuedCertificates > 0 ? ", chứng nhận đã cấp " + issuedCertificates : "")
                            + ")"
            );
        }
    }

    private List<ProductAttribute> replaceAttributesInternal(UUID productId, List<AttributeInput> inputs) {
        attributes.deleteAllByProductId(productId);
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        List<ProductAttribute> created = new ArrayList<>();
        int index = 0;
        for (AttributeInput input : inputs) {
            if (input == null) continue;
            String key = input.key() == null ? "" : input.key().trim();
            String value = input.value() == null ? "" : input.value().trim();
            if (key.isEmpty() && value.isEmpty()) continue;
            int order = input.sortOrder() != null ? input.sortOrder() : index;
            created.add(ProductAttribute.create(productId, key, value, order));
            index++;
        }
        if (created.isEmpty()) {
            return List.of();
        }
        return attributes.saveAllAndFlush(created);
    }

    private ProductAdminView toAdminView(Product product) {
        return ProductAdminView.from(
                product,
                images.findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(product.getId()),
                attributes.findByProductIdOrderBySortOrderAscAttrKeyAsc(product.getId())
        );
    }
}
