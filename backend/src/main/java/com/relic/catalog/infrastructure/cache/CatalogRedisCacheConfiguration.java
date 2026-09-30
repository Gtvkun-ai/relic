package com.relic.catalog.infrastructure.cache;

import com.relic.catalog.application.CatalogCacheNames;
import com.relic.catalog.application.CatalogModels.CatalogPage;
import com.relic.catalog.application.CatalogModels.CollectionSummary;
import com.relic.catalog.application.CatalogModels.ProductSummary;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * Toàn bộ policy Redis của Catalog V8 nằm tại đây.
 *
 * <h2>1. Boundary kiến trúc</h2>
 * <p>Application layer chỉ đánh dấu các query có thể cache bằng {@code @Cacheable}. Class này chịu trách nhiệm
 * những thứ mang tính hạ tầng:</p>
 * <ul>
 *     <li>Redis cache manager configuration;</li>
 *     <li>key prefix;</li>
 *     <li>TTL riêng cho từng cache;</li>
 *     <li>JSON serializer riêng cho từng value contract;</li>
 *     <li>search key generator;</li>
 *     <li>fail-open behavior khi Redis lỗi.</li>
 * </ul>
 *
 * <p>Nhờ đó {@code CatalogQueryService} không import {@code RedisTemplate}, Lettuce hay connection factory.
 * Nếu tương lai thay Redis bằng provider cache khác, use-case đọc không phải viết lại manual GET/SET plumbing.</p>
 *
 * <h2>2. Redis chỉ là derived cache</h2>
 * <p>PostgreSQL mới là source of truth. Vì thế restart Redis, mất toàn bộ key hoặc cache eviction không được làm mất
 * business data. Request kế tiếp chỉ MISS và warm lại cache từ PostgreSQL.</p>
 *
 * <h2>3. Không dùng config này cho security/lock/session</h2>
 * <p>Fail-open hợp lý cho read cache vì lỗi cache chỉ làm chậm request. Với distributed lock, rate limit hay session,
 * fail-open có thể phá correctness/security. Policy ở class này phải được hiểu là policy riêng của Catalog derived cache.</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
@EnableConfigurationProperties(CatalogCacheProperties.class)
public class CatalogRedisCacheConfiguration implements CachingConfigurer {

    /**
     * Tạo phần cấu hình Redis dùng chung cho tất cả cache Catalog.
     *
     * <h3>Không cache null</h3>
     * <p>V8 không muốn giữ negative result một cách vô thức. Ví dụ product chưa tồn tại lúc 10:00 nhưng được tạo lúc 10:01;
     * nếu null/404 bị cache dài thì UI vẫn không thấy product dù DB đã có.</p>
     *
     * <h3>Prefix key</h3>
     * <p>{@code computePrefixWith} cho key dạng:</p>
     * <pre>
     * relic:v8:<cache-name>::<business-key>
     * </pre>
     * <p>Prefix toàn cục giúp nhiều app/version dùng chung Redis mà không đụng key nhau; cache name phân loại value contract.</p>
     *
     * <h3>String key serializer</h3>
     * <p>Business key đã là slug/hash dễ đọc. Không dùng Java native serialization cho key vì Redis CLI sẽ khó debug.</p>
     *
     * <p>Bean này CHƯA đặt value serializer/TTL vì mỗi cache có type và freshness khác nhau. Hai thứ đó được gắn ở
     * {@link #catalogRedisCacheManagerCustomizer(CatalogCacheProperties, RedisCacheConfiguration, JsonMapper)}.</p>
     */
    @Bean
    RedisCacheConfiguration catalogRedisCacheDefaults(CatalogCacheProperties properties) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()
                .computePrefixWith(cacheName -> properties.keyPrefix() + cacheName + "::")
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        RedisSerializer.string()
                ));
    }

    /**
     * Gắn TTL + typed JSON serializer cho từng cache name.
     *
     * <h3>Vì sao không dùng một generic serializer có default typing?</h3>
     * <p>Mỗi cache name đã xác định chính xác type của value:</p>
     * <pre>
     * catalog-search-v1       -> CatalogPage
     * catalog-product-v1      -> ProductSummary
     * catalog-collections-v1  -> List&lt;CollectionSummary&gt;
     * </pre>
     * <p>Do đó ta có thể deserialize theo type cụ thể, không cần nhét Java class metadata vào payload và không cần bật
     * permissive polymorphic/default typing. Redis value vẫn là JSON quan sát được bằng CLI.</p>
     *
     * <h3>Vì sao collection cần JavaType?</h3>
     * <p>{@code List.class} một mình không chứa generic element type. Nếu deserialize raw List, Jackson có thể tạo
     * {@code List<Map>} thay vì {@code List<CollectionSummary>}. {@code constructCollectionType} giữ đúng root generic type.</p>
     *
     * <h3>TTL khác nhau</h3>
     * <ul>
     *     <li>search ngắn nhất: key diversity cao + dữ liệu price/status thay đổi;</li>
     *     <li>product trung bình: detail được đọc lặp nhiều;</li>
     *     <li>collections dài nhất: taxonomy đổi hiếm.</li>
     * </ul>
     *
     * <p>Checkout không đi qua ba cache này. Nó gọi {@code CatalogProducts} và PostgreSQL trực tiếp, nên storefront stale
     * trong TTL không đồng nghĩa transaction dùng stale price.</p>
     */
    @Bean
    RedisCacheManagerBuilderCustomizer catalogRedisCacheManagerCustomizer(
            CatalogCacheProperties properties,
            RedisCacheConfiguration catalogRedisCacheDefaults,
            JsonMapper jsonMapper
    ) {
        // Typed serializer cho page search.
        var searchSerializer = typedJsonSerializer(
                jsonMapper,
                jsonMapper.getTypeFactory().constructType(CatalogPage.class)
        );

        // Typed serializer cho product detail.
        var productSerializer = typedJsonSerializer(
                jsonMapper,
                jsonMapper.getTypeFactory().constructType(ProductSummary.class)
        );

        // Generic root List cần giữ element type CollectionSummary để cache HIT trả đúng record type.
        var collectionsType = jsonMapper.getTypeFactory()
                .constructCollectionType(List.class, CollectionSummary.class);
        var collectionsSerializer = typedJsonSerializer(jsonMapper, collectionsType);

        return builder -> builder
                .withCacheConfiguration(
                        CatalogCacheNames.SEARCH,
                        withValueSerializer(catalogRedisCacheDefaults, searchSerializer)
                                .entryTtl(properties.searchTtl())
                )
                .withCacheConfiguration(
                        CatalogCacheNames.PRODUCT,
                        withValueSerializer(catalogRedisCacheDefaults, productSerializer)
                                .entryTtl(properties.productTtl())
                )
                .withCacheConfiguration(
                        CatalogCacheNames.COLLECTIONS,
                        withValueSerializer(catalogRedisCacheDefaults, collectionsSerializer)
                                .entryTtl(properties.collectionsTtl())
                );
    }

    /**
     * Đăng ký generator bằng đúng bean name mà annotation trong CatalogQueryService tham chiếu.
     *
     * <p>Tách generator thành class riêng giúp unit test cache identity mà không cần khởi động Spring/Redis.</p>
     */
    @Bean(name = "catalogSearchKeyGenerator")
    KeyGenerator catalogSearchKeyGenerator() {
        return new CatalogSearchCacheKeyGenerator();
    }

    /**
     * Policy quan trọng nhất khi Redis gặp sự cố: FAIL OPEN về PostgreSQL.
     *
     * <h3>GET lỗi</h3>
     * <pre>
     * Redis GET -> exception
     *      |
     * log warning, KHÔNG rethrow
     *      |
     * Spring coi như MISS
     *      |
     * method thật -> PostgreSQL
     * </pre>
     *
     * <h3>PUT lỗi</h3>
     * <pre>
     * PostgreSQL trả data đúng
     *      |
     * Redis PUT -> exception
     *      |
     * log warning, KHÔNG rethrow
     *      |
     * response hiện tại vẫn thành công; chỉ mất cache hit cho request sau
     * </pre>
     *
     * <p>{@link LoggingCacheErrorHandler} được Spring thiết kế cho trường hợp cache provider error có thể bỏ qua.
     * Tham số {@code false} nghĩa là warning không in full stack trace mặc định để tránh log noise khi Redis outage kéo dài.
     * Exception vẫn được mô tả trong log message; khi cần điều tra sâu có thể tăng logging/observability riêng.</p>
     *
     * <p>Nhắc lại: không copy policy này sang state sống còn như session, distributed lock hoặc authorization decision.</p>
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler("com.relic.catalog.cache", false);
    }

    /**
     * Tạo Jackson serializer có runtime target type chính xác.
     *
     * <p>Return type dùng {@code RedisSerializer<Object>} để khớp API của {@link RedisCacheConfiguration}. Type thực tế dùng
     * cho deserialize nằm trong {@link JavaType}. Không có Java native serialization ở đây.</p>
     */
    private static RedisSerializer<Object> typedJsonSerializer(JsonMapper jsonMapper, JavaType javaType) {
        return new JacksonJsonRedisSerializer<>(jsonMapper, javaType);
    }

    /**
     * Clone base Redis cache config và thay value serializer, giữ nguyên prefix/key/null policy đã định nghĩa ở bean defaults.
     */
    private static RedisCacheConfiguration withValueSerializer(
            RedisCacheConfiguration base,
            RedisSerializer<Object> serializer
    ) {
        return base.serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(serializer)
        );
    }
}
