package com.relic.catalog.application;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductAttribute;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.domain.ProductImage;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.infrastructure.ProductAttributeRepository;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductImageRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.relic.catalog.application.CatalogModels.CatalogPage;
import static com.relic.catalog.application.CatalogModels.CollectionSummary;
import static com.relic.catalog.application.CatalogModels.ProductAttributeSummary;
import static com.relic.catalog.application.CatalogModels.ProductImageSummary;
import static com.relic.catalog.application.CatalogModels.ProductSummary;

/**
 * Application service chuyên phục vụ các truy vấn đọc công khai của Catalog.
 *
 * <h2>V8 đặt cache ở đây vì sao?</h2>
 * <p>Đây là boundary rất quan trọng. Ba method trong class này trả về read model dành cho UI:
 * search sản phẩm, xem chi tiết sản phẩm và xem danh sách collection. Chúng có đặc điểm:</p>
 * <ul>
 *     <li>đọc nhiều hơn ghi;</li>
 *     <li>nhiều user có thể nhận cùng một kết quả;</li>
 *     <li>kết quả có thể tái tạo hoàn toàn từ PostgreSQL;</li>
 *     <li>stale trong một cửa sổ TTL ngắn có thể chấp nhận ở storefront.</li>
 * </ul>
 *
 * <p>Vì vậy V8 cache các method này bằng Spring Cache. Class chỉ biết khái niệm
 * "kết quả use-case có thể cache", còn Redis host/port, serializer, TTL, prefix và policy khi Redis lỗi
 * đều nằm trong {@code catalog.infrastructure.cache}.</p>
 *
 * <h2>Điều KHÔNG được hiểu sai</h2>
 * <p>Class này KHÔNG phải contract mà Ordering dùng để chốt giá. Cart/Ordering dùng
 * {@link com.relic.catalog.CatalogProducts}; adapter của contract đó đọc PostgreSQL trực tiếp.
 * Vì thế:</p>
 * <pre>
 * Storefront/UI                 Checkout/transaction
 * CatalogQueryService          CatalogProducts
 *        |                           |
 *   Redis có thể HIT             KHÔNG cache
 *        |                           |
 * eventual freshness            PostgreSQL source of truth
 * </pre>
 *
 * <p>Nếu một product vừa đổi giá, UI có thể nhìn giá cũ cho tới khi TTL hết, nhưng checkout vẫn
 * revalidate từ PostgreSQL. Đây chính là ranh giới correctness mà V8 phải giữ.</p>
 *
 * <h2>Transaction + cache</h2>
 * <p>{@code @Transactional(readOnly = true)} bảo vệ phần thực thi method khi cache MISS và repository
 * phải đọc JPA. Khi cache HIT, Spring Cache có thể trả read model đã materialize mà không cần query DB.
 * Không cache JPA entity; chỉ cache DTO/record bất biến để tránh đưa persistence context/lazy proxy vào Redis.</p>
 */
@Service
@Transactional(readOnly = true)
public class CatalogQueryService {

    private final ProductRepository productRepository;
    private final ProductCollectionRepository collectionRepository;
    private final ProductImageRepository imageRepository;
    private final ProductAttributeRepository attributeRepository;

    public CatalogQueryService(
            ProductRepository productRepository,
            ProductCollectionRepository collectionRepository,
            ProductImageRepository imageRepository,
            ProductAttributeRepository attributeRepository
    ) {
        this.productRepository = productRepository;
        this.collectionRepository = collectionRepository;
        this.imageRepository = imageRepository;
        this.attributeRepository = attributeRepository;
    }

    /**
     * Tìm kiếm Catalog theo filter + sort + pagination.
     *
     * <h3>Dòng chạy khi cache MISS</h3>
     * <ol>
     *     <li>Spring Cache chặn lời gọi trước khi method chạy.</li>
     *     <li>{@code catalogSearchKeyGenerator} biến toàn bộ {@link CatalogQuery} thành canonical key rồi SHA-256.</li>
     *     <li>Redis không có key -> Spring gọi method thật.</li>
     *     <li>Repository query PostgreSQL.</li>
     *     <li>Entity được map sang {@link CatalogPage} thuần dữ liệu.</li>
     *     <li>Kết quả được serialize JSON và PUT vào Redis với TTL của search.</li>
     * </ol>
     *
     * <h3>Dòng chạy khi cache HIT</h3>
     * <p>Spring đọc JSON từ Redis, deserialize thành {@link CatalogPage} rồi trả thẳng cho caller.
     * Phần thân method này không chạy và PostgreSQL không bị query.</p>
     *
     * <p>Không dùng {@code key = "#query.toString()"}. {@code CatalogSearchCacheKeyGenerator}
     * canonicalize case của search text, BigDecimal scale, page/size/sort... để hai request có cùng semantics
     * không tạo hai entry khác nhau.</p>
     */
    @Cacheable(cacheNames = CatalogCacheNames.SEARCH, keyGenerator = "catalogSearchKeyGenerator")
    public CatalogPage search(CatalogQuery query) {
        // PageRequest phải được tạo từ query đã validate trong CatalogQuery constructor.
        // Nhờ vậy cache identity và DB query cùng dùng một bộ page/size/sort, tránh trường hợp key nói một kiểu
        // nhưng repository thực thi một kiểu khác.
        var pageable = PageRequest.of(query.page(), query.size(), query.sort().springSort());

        // Chỉ ACTIVE product được đưa ra public catalog. Nếu sau này business rule về visibility đổi,
        // phải xem lại cả repository predicate lẫn cache version/eviction policy.
        var result = productRepository.searchVisible(
                ProductStatus.ACTIVE,
                query.query(),
                query.collectionSlug(),
                query.minPrice(),
                query.maxPrice(),
                pageable
        );

        // Batch load ảnh + thuộc tính cho cả trang để tránh N+1 query.
        var pageProducts = result.getContent();
        var ids = pageProducts.stream().map(Product::getId).toList();
        var imagesByProduct = groupImages(ids);
        var attrsByProduct = groupAttributes(ids);

        // Chuyển entity -> immutable read model TRƯỚC khi cache.
        // Tuyệt đối không cache Product entity vì entity mang persistence semantics và có thể có lazy association.
        return new CatalogPage(
                pageProducts.stream()
                        .map(p -> toSummary(
                                p,
                                imagesByProduct.getOrDefault(p.getId(), List.of()),
                                attrsByProduct.getOrDefault(p.getId(), List.of())
                        ))
                        .toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.isFirst(),
                result.isLast()
        );
    }

    /**
     * Lấy chi tiết một product đang ACTIVE theo slug.
     *
     * <p>Slug là natural public identifier nên có thể dùng trực tiếp làm key. Cache namespace đã có prefix/version,
     * nên key thực tế trong Redis có dạng:</p>
     * <pre>
     * relic:v8:catalog-product-v1::obsidian-relay-model
     * </pre>
     *
     * <p>Trường hợp không tìm thấy product sẽ ném {@link CatalogProductNotFoundException}. Vì method không trả về
     * bình thường nên Spring Cache không PUT một negative/null entry. Điều này giúp một product mới được tạo sau đó
     * không bị "kẹt 404" chỉ vì trước đó đã từng lookup thất bại.</p>
     */
    @Cacheable(cacheNames = CatalogCacheNames.PRODUCT, key = "#p0")
    public ProductSummary findBySlug(String slug) {
        return productRepository.findBySlugAndStatus(slug, ProductStatus.ACTIVE)
                .map(product -> toSummary(
                        product,
                        imageRepository.findByProductIdOrderByPrimaryDescSortOrderAscCreatedAtAsc(product.getId()),
                        attributeRepository.findByProductIdOrderBySortOrderAscAttrKeyAsc(product.getId())
                ))
                .orElseThrow(() -> new CatalogProductNotFoundException(slug));
    }

    /**
     * Trả danh sách collection đang active.
     *
     * <p>Method không có tham số nên dùng key cố định {@code all}. Collection taxonomy đổi hiếm hơn product
     * price/status, vì vậy infrastructure cho cache này TTL dài hơn. Nếu sau này API có locale/filter khác nhau,
     * không được tiếp tục dùng một key {@code all}; các input ảnh hưởng kết quả phải trở thành một phần cache identity.</p>
     */
    @Cacheable(cacheNames = CatalogCacheNames.COLLECTIONS, key = "'all'")
    public List<CollectionSummary> listCollections() {
        return collectionRepository.findAllByActiveTrueOrderByNameAsc()
                .stream()
                .map(this::toCollectionSummary)
                .toList();
    }

    /**
     * Tạo snapshot read-only dùng cho UI/cache.
     *
     * <p>Giữ mapping trong application service giúp cache value không phụ thuộc JPA entity serializer.
     * Khi cache HIT, toàn bộ object graph cần thiết đã nằm trong {@link ProductSummary}; không cần mở persistence context.</p>
     */
    private ProductSummary toSummary(
            Product product,
            List<ProductImage> rawImages,
            List<ProductAttribute> rawAttributes
    ) {
        List<ProductImageSummary> images = rawImages == null ? List.of() : rawImages.stream()
                .map(img -> new ProductImageSummary(img.getId(), img.getImageUrl(), img.getSortOrder(), img.isPrimary()))
                .toList();
        String primaryImageUrl = images.isEmpty() ? null : images.getFirst().imageUrl();
        List<ProductAttributeSummary> attributes = rawAttributes == null ? List.of() : rawAttributes.stream()
                .map(attr -> new ProductAttributeSummary(attr.getId(), attr.getAttrKey(), attr.getAttrValue(), attr.getSortOrder()))
                .toList();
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
                product.getEditionSize(),
                primaryImageUrl,
                images,
                attributes,
                product.getStory()
        );
    }

    private Map<UUID, List<ProductImage>> groupImages(List<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<ProductImage>> grouped = new LinkedHashMap<>();
        for (ProductImage img : imageRepository.findByProductIdInOrderByPrimaryDescSortOrderAscCreatedAtAsc(productIds)) {
            grouped.computeIfAbsent(img.getProductId(), ignored -> new ArrayList<>()).add(img);
        }
        return grouped;
    }

    private Map<UUID, List<ProductAttribute>> groupAttributes(List<UUID> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<ProductAttribute>> grouped = new LinkedHashMap<>();
        for (ProductAttribute attr : attributeRepository.findByProductIdInOrderBySortOrderAscAttrKeyAsc(productIds)) {
            grouped.computeIfAbsent(attr.getProductId(), ignored -> new ArrayList<>()).add(attr);
        }
        return grouped;
    }

    /**
     * Collection cũng được map thành record nhỏ thay vì nhét {@link ProductCollection} entity vào cache payload.
     */
    private CollectionSummary toCollectionSummary(ProductCollection collection) {
        return new CollectionSummary(collection.getSlug(), collection.getName(), collection.getDescription());
    }
}
