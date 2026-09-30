package com.relic.catalog;

import com.relic.catalog.application.CatalogQueryService;
import com.relic.catalog.domain.Product;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test chứng minh failure policy quan trọng nhất của V8: Redis chết thì Catalog vẫn đọc được PostgreSQL.
 *
 * <h2>Vì sao cần test riêng?</h2>
 * <p>{@link CatalogRedisCacheIntegrationTest} chứng minh đường happy-path với Redis thật. Nhưng ADR-0008 còn cam kết
 * Redis chỉ là accelerator và outage không được biến public catalog thành outage. Nếu chỉ viết comment mà không có test,
 * một thay đổi {@code CacheErrorHandler} trong tương lai có thể vô tình biến cache thành dependency bắt buộc.</p>
 *
 * <h2>Cách test mô phỏng Redis outage</h2>
 * <p>Test KHÔNG import Redis Testcontainer. Thay vào đó nó bật Spring Redis cache nhưng trỏ connection tới
 * {@code 127.0.0.1:1}, một endpoint cố ý không có Redis service. Timeout được giữ rất ngắn để lỗi kết nối xảy ra nhanh.</p>
 *
 * <p>Dòng chạy mong đợi:</p>
 * <pre>
 * @Cacheable GET
 *      |
 * Redis connection refused
 *      |
 * LoggingCacheErrorHandler log + ignore
 *      |
 * method thật chạy
 *      |
 * PostgreSQL trả ProductSummary
 *      |
 * cache PUT tiếp tục lỗi nhưng cũng bị ignore
 *      |
 * caller vẫn nhận dữ liệu đúng
 * </pre>
 */
@SpringBootTest(properties = {
        "spring.cache.type=redis",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1",
        "spring.data.redis.password=",
        "spring.data.redis.connect-timeout=100ms",
        "spring.data.redis.timeout=100ms"
})
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class CatalogRedisFailOpenIntegrationTest {

    @Autowired
    private CatalogQueryService catalogQueryService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductCollectionRepository collectionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanCatalog() {
        // PostgreSQL vẫn là source of truth nên test reset DB như các Catalog integration test khác.
        productRepository.deleteAllInBatch();
        collectionRepository.deleteAllInBatch();
    }

    @Test
    void redisOutageDoesNotBreakProductDetailRead() {
        var product = productRepository.saveAndFlush(Product.active(
                "redis-outage-proof",
                "Redis Outage Proof",
                "This product must still be readable when cache is unavailable",
                new BigDecimal("250000.00"),
                "VND",
                null,
                false,
                null
        ));

        // Cả GET cache lẫn PUT cache đều sẽ lỗi kết nối Redis.
        // Assertion quan trọng là exception cache không thoát ra ngoài request path.
        var firstRead = catalogQueryService.findBySlug(product.getSlug());
        assertThat(firstRead.price()).isEqualByComparingTo("250000.00");

        // Đổi source of truth để chứng minh request sau thực sự tiếp tục fallback DB,
        // không dựa vào một in-memory result vô tình còn giữ từ lần trước.
        jdbcTemplate.update(
                "update products set price = ?, updated_at = now() where id = ?",
                new BigDecimal("275000.00"),
                product.getId()
        );

        var secondRead = catalogQueryService.findBySlug(product.getSlug());
        assertThat(secondRead.price()).isEqualByComparingTo("275000.00");
    }
}
