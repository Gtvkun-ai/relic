package com.relic.catalog;

import com.relic.catalog.application.CatalogCacheNames;
import com.relic.catalog.CatalogProducts;
import com.relic.catalog.application.CatalogQuery;
import com.relic.catalog.application.CatalogQueryService;
import com.relic.catalog.application.CatalogSort;
import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import com.relic.testsupport.RedisTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test V8: PostgreSQL thật + Redis thật + Spring Cache proxy thật.
 *
 * <p>Test này không mock repository/cache. Nó chứng minh các invariant quan trọng của V8:</p>
 * <ol>
 *     <li>query lần đầu đọc PostgreSQL và materialize JSON value trong Redis;</li>
 *     <li>query lần sau có thể trả snapshot cũ từ cache dù DB đã đổi trực tiếp;</li>
 *     <li>evict cache làm lần đọc tiếp theo quay lại source of truth;</li>
 *     <li>TTL thực sự tồn tại trên Redis key, không chỉ nằm trong comment/config Java;</li>
 *     <li>equivalent search query dùng chung canonical SHA-256 key;</li>
 *     <li>typed serializer của collection deserialize đúng record thay vì raw Map;</li>
 *     <li>CatalogProducts dùng cho transaction bỏ qua stale UI cache và đọc PostgreSQL hiện tại.</li>
 * </ol>
 */
@SpringBootTest(properties = {
        "spring.cache.type=redis",
        "relic.catalog.cache.search-ttl=PT30S",
        "relic.catalog.cache.product-ttl=PT30S",
        "relic.catalog.cache.collections-ttl=PT30S"
})
@Import({PostgresTestcontainersConfiguration.class, RedisTestcontainersConfiguration.class})
@ActiveProfiles("test")
class CatalogRedisCacheIntegrationTest {

    private static final String KEY_PREFIX = "relic:v8:";

    @Autowired
    private CatalogQueryService catalogQueryService;

    /**
     * Public contract liên-module của Catalog. Autowire ở đây để chứng minh nó KHÔNG đi qua Redis cache UI.
     */
    @Autowired
    private CatalogProducts catalogProducts;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductCollectionRepository collectionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void resetState() {
        // Database reset giống CatalogPostgresIntegrationTest.
        productRepository.deleteAllInBatch();
        collectionRepository.deleteAllInBatch();

        // Không FLUSHALL vì test chỉ nên sở hữu cache của RELIC; clear đúng cache name giữ scope rõ ràng.
        clearCache(CatalogCacheNames.SEARCH);
        clearCache(CatalogCacheNames.PRODUCT);
        clearCache(CatalogCacheNames.COLLECTIONS);
    }

    @Test
    void productDetailIsJsonCachedWithTtlAndEvictionReturnsToPostgres() {
        var product = seedProduct(
                "obsidian-relay-model",
                "Obsidian Relay Model",
                "Black glass relay object",
                "1490000.00"
        );

        // MISS: method thật chạy, JPA đọc PostgreSQL, kết quả được serialize JSON vào Redis.
        var first = catalogQueryService.findBySlug(product.getSlug());
        assertThat(first.price()).isEqualByComparingTo("1490000.00");

        var redisKey = singleKey(KEY_PREFIX + CatalogCacheNames.PRODUCT + "::*");
        var rawJson = redisTemplate.opsForValue().get(redisKey);
        var ttlSeconds = redisTemplate.getExpire(redisKey, TimeUnit.SECONDS);

        assertThat(rawJson)
                .isNotBlank()
                .contains("obsidian-relay-model")
                .contains("1490000");
        assertThat(ttlSeconds).isBetween(1L, 30L);

        // Giả lập admin/SQL bên ngoài đổi giá nhưng CHƯA invalidation cache.
        // Dùng JDBC trực tiếp để test không vô tình đi qua cùng persistence context/JPA entity.
        jdbcTemplate.update(
                "update products set price = ?, updated_at = now() where id = ?",
                new BigDecimal("1690000.00"),
                product.getId()
        );

        // HIT: storefront vẫn thấy snapshot cũ trong cửa sổ TTL. Đây là eventual freshness có chủ đích.
        var cached = catalogQueryService.findBySlug(product.getSlug());
        assertThat(cached.price()).isEqualByComparingTo("1490000.00");

        // V9 khi có Catalog command thật sẽ gọi invalidation sau commit. V8 dùng manual eviction ở test
        // để chứng minh sau invalidation request lập tức quay về PostgreSQL.
        Objects.requireNonNull(cacheManager.getCache(CatalogCacheNames.PRODUCT)).evict(product.getSlug());

        var refreshed = catalogQueryService.findBySlug(product.getSlug());
        assertThat(refreshed.price()).isEqualByComparingTo("1690000.00");
    }


    @Test
    void transactionalCatalogContractBypassesStaleUiCacheAndReadsCurrentPostgresPrice() {
        var product = seedProduct(
                "price-boundary-proof",
                "Price Boundary Proof",
                "Product used to prove UI cache is not transaction truth",
                "1490000.00"
        );

        // Bước 1: warm product-detail cache ở giá cũ. Từ thời điểm này Redis giữ snapshot 1.490.000.
        var uiSnapshot = catalogQueryService.findBySlug(product.getSlug());
        assertThat(uiSnapshot.price()).isEqualByComparingTo("1490000.00");

        // Bước 2: giả lập merchant/admin đổi giá trực tiếp ở source of truth.
        jdbcTemplate.update(
                "update products set price = ?, updated_at = now() where id = ?",
                new BigDecimal("1690000.00"),
                product.getId()
        );

        // Bước 3: UI read path vẫn HIT cache và nhìn snapshot cũ trong TTL. Đây là behavior được chấp nhận.
        assertThat(catalogQueryService.findBySlug(product.getSlug()).price())
                .isEqualByComparingTo("1490000.00");

        // Bước 4: contract dùng cho Cart/Ordering phải bỏ qua Redis và đọc PostgreSQL hiện tại.
        // Nếu ai đó lỡ thêm @Cacheable vào CatalogProductsAdapter, assertion này sẽ bắt được regression.
        var transactionView = catalogProducts.findSellableProduct(product.getId()).orElseThrow();
        assertThat(transactionView.price()).isEqualByComparingTo("1690000.00");
    }

    @Test
    void equivalentSearchQueriesShareOneRedisEntry() {
        var product = seedProduct(
                "moon-field-notes",
                "Moon Field Notes",
                "Lunar moon observation notebook",
                "690000.00"
        );

        var firstQuery = new CatalogQuery(
                "MOON",
                "print-editions",
                new BigDecimal("600000.0"),
                new BigDecimal("800000.00"),
                0,
                12,
                CatalogSort.PRICE_ASC
        );

        var first = catalogQueryService.search(firstQuery);
        assertThat(first.items()).singleElement().satisfies(item ->
                assertThat(item.name()).isEqualTo("Moon Field Notes")
        );

        // Đổi tên trực tiếp nhưng description vẫn chứa "moon" nên query DB vẫn match nếu cache miss.
        jdbcTemplate.update(
                "update products set name = ?, updated_at = now() where id = ?",
                "Changed In PostgreSQL",
                product.getId()
        );

        // q khác case + money khác scale nhưng semantics giống nhau => cùng SHA-256 cache key.
        var equivalentQuery = new CatalogQuery(
                "moon",
                "print-editions",
                new BigDecimal("600000.00"),
                new BigDecimal("800000"),
                0,
                12,
                CatalogSort.PRICE_ASC
        );
        var second = catalogQueryService.search(equivalentQuery);

        assertThat(second.items()).singleElement().satisfies(item ->
                assertThat(item.name()).isEqualTo("Moon Field Notes")
        );
        assertThat(keys(KEY_PREFIX + CatalogCacheNames.SEARCH + "::*")).hasSize(1);
    }

    @Test
    void collectionsUseASeparateLongLivedCacheNamespace() {
        collectionRepository.saveAndFlush(ProductCollection.active(
                "archive-objects",
                "Archive Objects",
                "Physical archive objects"
        ));

        var collections = catalogQueryService.listCollections();

        assertThat(collections).singleElement().satisfies(collection -> {
            assertThat(collection.slug()).isEqualTo("archive-objects");
            assertThat(collection.name()).isEqualTo("Archive Objects");
        });
        assertThat(keys(KEY_PREFIX + CatalogCacheNames.COLLECTIONS + "::*")).hasSize(1);

        // Đây còn là bài test quan trọng cho typed serializer của root List<CollectionSummary>.
        // Nếu serializer deserialize thành List<Map> thay vì record thật, lần HIT thứ hai sẽ fail/cast sai.
        jdbcTemplate.update(
                "update product_collections set name = ?, updated_at = now() where slug = ?",
                "Changed In PostgreSQL",
                "archive-objects"
        );

        var cachedCollections = catalogQueryService.listCollections();
        assertThat(cachedCollections).singleElement().satisfies(collection ->
                assertThat(collection.name()).isEqualTo("Archive Objects")
        );
    }

    private Product seedProduct(String slug, String name, String description, String price) {
        var collection = collectionRepository.findAllByActiveTrueOrderByNameAsc().stream()
                .filter(existing -> existing.getSlug().equals("print-editions"))
                .findFirst()
                .orElseGet(() -> collectionRepository.saveAndFlush(ProductCollection.active(
                        "print-editions",
                        "Print Editions",
                        "Numbered paper editions"
                )));

        return productRepository.saveAndFlush(Product.active(
                slug,
                name,
                description,
                new BigDecimal(price),
                "VND",
                collection,
                true,
                120
        ));
    }

    private void clearCache(String cacheName) {
        Objects.requireNonNull(cacheManager.getCache(cacheName)).clear();
    }

    private String singleKey(String pattern) {
        var deadline = System.currentTimeMillis() + 3000;
        Set<String> keys = Set.of();
        while (System.currentTimeMillis() < deadline) {
            keys = keys(pattern);
            if (!keys.isEmpty()) {
                break;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertThat(keys).hasSize(1);
        return keys.iterator().next();
    }

    private Set<String> keys(String pattern) {
        var deadline = System.currentTimeMillis() + 3000;
        Set<String> keys = null;
        while (System.currentTimeMillis() < deadline) {
            keys = redisTemplate.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                return keys;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return keys == null ? Set.of() : keys;
    }
}
