package com.relic.catalog.application;

import com.relic.catalog.CatalogProducts;
import com.relic.catalog.domain.ProductImage;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.infrastructure.ProductImageRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter triển khai public contract {@link CatalogProducts} mà các module khác được phép dùng.
 *
 * <h2>V8: class này CỐ Ý không cache</h2>
 * <p>Đây là điểm rất dễ làm sai khi thêm Redis. {@link CatalogQueryService} phục vụ storefront/UI nên có thể chấp nhận
 * eventual freshness ngắn. Nhưng {@code CatalogProducts} được Cart/Ordering dùng như business verification boundary:</p>
 * <pre>
 * Cart / Ordering
 *      |
 * CatalogProducts
 *      |
 * ProductRepository
 *      |
 * PostgreSQL
 * </pre>
 *
 * <p>Nếu thêm {@code @Cacheable} vào adapter này, một giá/status cũ trong Redis có thể lọt vào checkout. Vì vậy V8 chỉ cache
 * read model công khai; contract liên-module này luôn đọc source of truth.</p>
 *
 * <h2>Vì sao class package-private?</h2>
 * <p>Module khác chỉ được phụ thuộc vào interface {@link CatalogProducts}. Chúng không được biết adapter cụ thể hay lấy
 * {@link ProductRepository} trực tiếp. Điều đó giữ public surface của Catalog nhỏ và ngăn persistence detail rò sang module khác.</p>
 */
@Component
@Transactional(readOnly = true)
class CatalogProductsAdapter implements CatalogProducts {

    private final ProductRepository productRepository;
    private final ProductImageRepository imageRepository;

    CatalogProductsAdapter(ProductRepository productRepository, ProductImageRepository imageRepository) {
        this.productRepository = productRepository;
        this.imageRepository = imageRepository;
    }

    /**
     * Inventory chỉ cần edition metadata của product ACTIVE nên contract trả đúng lượng dữ liệu tối thiểu đó.
     * Không reuse {@link CatalogModels.ProductSummary} chỉ vì nó đã tồn tại; read model UI và business contract có mục đích khác nhau.
     */
    @Override
    public java.util.List<ProductReference> listActiveEditions() {
        return productRepository.findAll().stream()
                .filter(product -> product.getStatus() == ProductStatus.ACTIVE && product.isLimitedEdition())
                .map(product -> new ProductReference(product.getId(), true, product.getEditionSize()))
                .toList();
    }

    @Override
    public java.util.List<RankedProduct> findActiveSummaries(java.util.Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        var activeProducts = productRepository.findAllById(ids).stream()
                .filter(product -> product.getStatus() == ProductStatus.ACTIVE)
                .toList();
        Map<UUID, String> primaryImages = primaryImageByProduct(activeProducts.stream().map(p -> p.getId()).toList());
        return activeProducts.stream()
                .map(product -> new RankedProduct(
                        product.getId(),
                        product.getSlug(),
                        product.getName(),
                        primaryImages.get(product.getId())
                ))
                .toList();
    }

    @Override
    public List<String> findProductImageUrls(UUID productId) {
        if (productId == null) {
            return List.of();
        }
        return imageRepository.findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(productId).stream()
                .map(ProductImage::getImageUrl)
                .toList();
    }

    @Override
    public Optional<ProductReference> findActiveProduct(UUID productId) {
        return productRepository.findByIdAndStatus(productId, ProductStatus.ACTIVE)
                .map(product -> new ProductReference(
                        product.getId(),
                        product.isLimitedEdition(),
                        product.getEditionSize()
                ));
    }

    /**
     * Cart/Ordering lấy snapshot tên/giá hiện hành trực tiếp từ PostgreSQL.
     *
     * <p>Đặc biệt với checkout, caller phải xem đây là dữ liệu revalidation hiện tại, không phải giá đã cache từ storefront.</p>
     */
    @Override
    public Optional<SellableProduct> findSellableProduct(UUID productId) {
        return productRepository.findByIdAndStatus(productId, ProductStatus.ACTIVE)
                .map(product -> {
                    String primaryImage = imageRepository
                            .findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(product.getId())
                            .stream()
                            .findFirst()
                            .map(ProductImage::getImageUrl)
                            .orElse(null);
                    return new SellableProduct(
                            product.getId(),
                            product.getSlug(),
                            product.getName(),
                            product.getPrice(),
                            product.getCurrency(),
                            primaryImage
                    );
                });
    }

    private Map<UUID, String> primaryImageByProduct(List<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> result = new LinkedHashMap<>();
        for (ProductImage image : imageRepository.findByProductIdInOrderByPrimaryDescSortOrderAscCreatedAtAsc(productIds)) {
            result.putIfAbsent(image.getProductId(), image.getImageUrl());
        }
        return result;
    }
}
