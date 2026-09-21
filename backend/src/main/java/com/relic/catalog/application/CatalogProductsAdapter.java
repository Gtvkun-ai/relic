package com.relic.catalog.application;

import com.relic.catalog.CatalogProducts;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Adapter biến model nội bộ của Catalog thành các contract công khai nhỏ.
 *
 * <p>Class cố ý package-private: module khác chỉ được inject {@link CatalogProducts},
 * không được gọi thẳng adapter/repository.</p>
 */
@Component
@Transactional(readOnly = true)
class CatalogProductsAdapter implements CatalogProducts {

    private final ProductRepository productRepository;

    CatalogProductsAdapter(ProductRepository productRepository) {
        this.productRepository = productRepository;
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
