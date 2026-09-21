package com.relic.catalog.application;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static com.relic.catalog.application.CatalogModels.CatalogPage;
import static com.relic.catalog.application.CatalogModels.CollectionSummary;
import static com.relic.catalog.application.CatalogModels.ProductSummary;

@Service
@Transactional(readOnly = true)
public class CatalogQueryService {

    private final ProductRepository productRepository;
    private final ProductCollectionRepository collectionRepository;

    public CatalogQueryService(
            ProductRepository productRepository,
            ProductCollectionRepository collectionRepository
    ) {
        this.productRepository = productRepository;
        this.collectionRepository = collectionRepository;
    }

    /**
     * Cache search page theo toàn bộ normalized query.
     *
     * <p>KeyGenerator riêng canonicalize filter rồi hash SHA-256 để key ngắn và ổn định. Cache chỉ
     * bọc read model công khai; các module giao dịch như Ordering vẫn đi qua CatalogProducts và đọc
     * source of truth trực tiếp.</p>
     */
    @Cacheable(cacheNames = CatalogCacheNames.SEARCH, keyGenerator = "catalogSearchKeyGenerator")
    public CatalogPage search(CatalogQuery query) {
        var pageable = PageRequest.of(query.page(), query.size(), query.sort().springSort());
        var result = productRepository.searchVisible(
                ProductStatus.ACTIVE,
                query.query(),
                query.collectionSlug(),
                query.minPrice(),
                query.maxPrice(),
                pageable
        );

        return new CatalogPage(
                result.getContent().stream().map(this::toSummary).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.isFirst(),
                result.isLast()
        );
    }

    /**
     * Product detail là read-heavy path tự nhiên và slug là cache key ổn định.
     * Exception "not found" không được cache vì @Cacheable chỉ lưu khi method trả về bình thường.
     */
    @Cacheable(cacheNames = CatalogCacheNames.PRODUCT, key = "#p0")
    public ProductSummary findBySlug(String slug) {
        return productRepository.findBySlugAndStatus(slug, ProductStatus.ACTIVE)
                .map(this::toSummary)
                .orElseThrow(() -> new CatalogProductNotFoundException(slug));
    }

    /**
     * Collection taxonomy thay đổi ít hơn product price/status nên cache này có TTL dài hơn.
     */
    @Cacheable(cacheNames = CatalogCacheNames.COLLECTIONS, key = "'all'")
    public List<CollectionSummary> listCollections() {
        return collectionRepository.findAllByActiveTrueOrderByNameAsc()
                .stream()
                .map(this::toCollectionSummary)
                .toList();
    }

    private ProductSummary toSummary(Product product) {
        return new ProductSummary(
                product.getId(),
                product.getSlug(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getCurrency(),
                product.getStatus().name(),
                product.getCollection() == null ? null : toCollectionSummary(product.getCollection()),
                product.isLimitedEdition(),
                product.getEditionSize()
        );
    }

    private CollectionSummary toCollectionSummary(ProductCollection collection) {
        return new CollectionSummary(collection.getSlug(), collection.getName(), collection.getDescription());
    }
}
