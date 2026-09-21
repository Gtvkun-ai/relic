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
 * Infrastructure policy của Redis catalog cache.
 *
 * <h2>Vì sao dùng Spring Cache thay vì gọi RedisTemplate trong CatalogQueryService?</h2>
 * <p>Application service chỉ nên diễn tả "kết quả use-case này có thể cache". Redis connection,
 * JSON serializer, TTL, prefix và fail-open policy đều là infrastructure concern. Spring Cache
 * giữ phần lớn plumbing đó ra khỏi query code.</p>
 *
 * <h2>Vì sao fail-open?</h2>
 * <p>PostgreSQL mới là source of truth. Nếu Redis chết, việc xem catalog có thể chậm hơn nhưng không
 * nên biến thành HTTP 500. {@link LoggingCacheErrorHandler} log warning rồi bỏ qua lỗi cache; Spring
 * tiếp tục gọi method thật và đọc PostgreSQL. Điều này chỉ phù hợp vì cache KHÔNG chứa state bắt buộc
 * để bảo toàn nghiệp vụ.</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
@EnableConfigurationProperties(CatalogCacheProperties.class)
public class CatalogRedisCacheConfiguration implements CachingConfigurer {

    /**
     * Default config dùng chung cho key/prefix/null policy.
     *
     * <p>Không dùng Java native serialization. Cũng không dùng generic polymorphic JSON serializer
     * với type-id lấy từ payload vì cache name đã biết chính xác value type. Mỗi cache bên dưới dùng
     * một {@link JacksonJsonRedisSerializer} typed rõ ràng; cách này vừa cho JSON dễ debug vừa tránh
     * phải bật permissive default typing.</p>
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
     * Mỗi read model có freshness requirement và value type khác nhau.
     *
     * <ul>
     *     <li>search: ngắn nhất vì filter/page có nhiều key và giá/status có thể đổi;</li>
     *     <li>product detail: dài hơn một chút để giảm repeated product lookup;</li>
     *     <li>collections: dài nhất vì taxonomy thay đổi hiếm hơn.</li>
     * </ul>
     *
     * <p>Checkout V5 KHÔNG đọc các cache này; nó gọi public CatalogProducts contract trực tiếp vào
     * PostgreSQL để revalidate giá/status. Vì vậy stale storefront cache không biến thành stale
     * transaction price.</p>
     */
    @Bean
    RedisCacheManagerBuilderCustomizer catalogRedisCacheManagerCustomizer(
            CatalogCacheProperties properties,
            RedisCacheConfiguration catalogRedisCacheDefaults,
            JsonMapper jsonMapper
    ) {
        var searchSerializer = typedJsonSerializer(jsonMapper, jsonMapper.getTypeFactory().constructType(CatalogPage.class));
        var productSerializer = typedJsonSerializer(jsonMapper, jsonMapper.getTypeFactory().constructType(ProductSummary.class));
        var collectionsType = jsonMapper.getTypeFactory().constructCollectionType(List.class, CollectionSummary.class);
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

    @Bean(name = "catalogSearchKeyGenerator")
    KeyGenerator catalogSearchKeyGenerator() {
        return new CatalogSearchCacheKeyGenerator();
    }

    /**
     * Redis là accelerator, không phải dependency sống còn của request read-only.
     *
     * <p>Handler này intentionally KHÔNG rethrow cache provider exception. Khi GET cache lỗi,
     * @Cacheable coi như miss và chạy method thật; PUT lỗi cũng chỉ làm mất hit tương lai. Nếu sau
     * này Redis được dùng cho distributed lock/rate limit/session thì KHÔNG được tái sử dụng policy
     * fail-open này một cách máy móc vì semantics khi đó khác hoàn toàn.</p>
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler("com.relic.catalog.cache", false);
    }

    private static RedisSerializer<Object> typedJsonSerializer(JsonMapper jsonMapper, JavaType javaType) {
        // Generic parameter để Object nhằm khớp RedisCacheConfiguration's value SerializationPair<Object>;
        // JavaType mới là contract runtime chính xác dùng cho serialize/deserialize.
        return new JacksonJsonRedisSerializer<>(jsonMapper, javaType);
    }

    private static RedisCacheConfiguration withValueSerializer(
            RedisCacheConfiguration base,
            RedisSerializer<Object> serializer
    ) {
        return base.serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(serializer)
        );
    }
}
