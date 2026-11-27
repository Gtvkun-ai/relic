package com.relic.catalog.application;

import com.relic.catalog.CatalogProducts;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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

    CatalogProductsAdapter(ProductRepository productRepository) {
        this.productRepository = productRepository;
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
        return productRepository.findAllById(ids).stream()
                .filter(product -> product.getStatus() == ProductStatus.ACTIVE)
                .map(product -> new RankedProduct(product.getId(), product.getSlug(), product.getName())).toList();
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
                .map(product -> new SellableProduct(
                        product.getId(),
                        product.getSlug(),
                        product.getName(),
                        product.getPrice(),
                        product.getCurrency()
                ));
    }
}
