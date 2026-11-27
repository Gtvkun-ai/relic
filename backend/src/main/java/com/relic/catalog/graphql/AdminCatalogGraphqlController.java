package com.relic.catalog.graphql;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.drop.DropItem;
import com.relic.catalog.drop.DropRepository;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** V14: read model quản trị thuộc Catalog; không mở entity JPA trực tiếp cho GraphQL. */
@Controller
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
@Transactional(readOnly = true)
public class AdminCatalogGraphqlController {
    private final ProductRepository products;
    private final ProductCollectionRepository collections;
    private final DropRepository drops;

    public AdminCatalogGraphqlController(ProductRepository products, ProductCollectionRepository collections, DropRepository drops) {
        this.products = products;
        this.collections = collections;
        this.drops = drops;
    }

    // String giữ chính xác count kiểu long và giá BigDecimal; GraphQL Int chỉ có 32 bit.
    public record CatalogSummary(String products, String activeProducts, String archivedProducts, String collections, String drops) {}
    public record AdminCollection(String id, String slug, String name, String description, boolean active) {
        static AdminCollection from(ProductCollection c) {
            return c == null ? null : new AdminCollection(c.getId().toString(), c.getSlug(), c.getName(), c.getDescription(), c.isActive());
        }
    }
    public record AdminDrop(String id, String slug, String name, String productId, int editionSize, int perAccountLimit,
                            String opensAt, String closesAt, String status) {
        static AdminDrop from(DropItem d) {
            return d == null ? null : new AdminDrop(d.getId().toString(), d.getSlug(), d.getName(), d.getProductId().toString(),
                    d.getEditionSize(), d.getPerAccountLimit(), d.getOpensAt().toString(), d.getClosesAt().toString(), d.getStatus());
        }
    }
    public record AdminProduct(String id, String slug, String name, String description, String price, String currency,
                               ProductStatus status, boolean limitedEdition, Integer editionSize, AdminCollection collection, AdminDrop drop) {
        static AdminProduct from(Product p, DropItem d) {
            return new AdminProduct(p.getId().toString(), p.getSlug(), p.getName(), p.getDescription(), p.getPrice().toPlainString(),
                    p.getCurrency(), p.getStatus(), p.isLimitedEdition(), p.getEditionSize(), AdminCollection.from(p.getCollection()), AdminDrop.from(d));
        }
    }
    public record PageView<T>(List<T> items, String totalItems, int totalPages, int page) {
        static <T> PageView<T> from(Page<?> source, List<T> items) {
            return new PageView<>(items, Long.toString(source.getTotalElements()), source.getTotalPages(), source.getNumber());
        }
    }

    @QueryMapping
    public CatalogSummary catalogSummary() {
        return new CatalogSummary(Long.toString(products.count()), Long.toString(products.countByStatus(ProductStatus.ACTIVE)),
                Long.toString(products.countByStatus(ProductStatus.ARCHIVED)), Long.toString(collections.count()), Long.toString(drops.count()));
    }

    @QueryMapping
    public PageView<AdminProduct> adminProducts(@Argument int page, @Argument int size, @Argument ProductStatus status) {
        var result = products.adminPage(status, paging(page, size));
        // Batch truy vấn Drop theo cả trang, không gọi repository một lần cho mỗi sản phẩm.
        var ids = result.getContent().stream().map(Product::getId).toList();
        Map<UUID, DropItem> byProduct = ids.isEmpty() ? Map.of() : drops.findByProductIdIn(ids).stream()
                .collect(Collectors.toMap(DropItem::getProductId, Function.identity()));
        return PageView.from(result, result.stream().map(p -> AdminProduct.from(p, byProduct.get(p.getId()))).toList());
    }

    @QueryMapping
    public PageView<AdminCollection> adminCollections(@Argument int page, @Argument int size) {
        var result = collections.findAll(paging(page, size));
        return PageView.from(result, result.stream().map(AdminCollection::from).toList());
    }

    @QueryMapping
    public PageView<AdminDrop> adminDrops(@Argument int page, @Argument int size) {
        var result = drops.findAll(paging(page, size));
        return PageView.from(result, result.stream().map(AdminDrop::from).toList());
    }

    private PageRequest paging(int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 50) {
            throw new IllegalArgumentException("Trang phải từ 0 đến 10000, kích thước trang từ 1 đến 50");
        }
        // Tie-break bằng ID để phân trang ổn định khi nhiều bản ghi trùng tên.
        return PageRequest.of(page, size, Sort.by("name", "id"));
    }
}
