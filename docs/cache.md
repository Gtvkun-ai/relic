# RELIC V8 — Redis Catalog Cache

## 1. Mục tiêu thật của V8

V8 không thêm Redis chỉ để có thêm một logo trong sơ đồ kiến trúc. Trước V8, RELIC đã có read path Catalog thật:

```text
GET /api/v1/products
GET /api/v1/products/{slug}
GET /api/v1/collections
        ↓
CatalogQueryService
        ↓
JPA query
        ↓
PostgreSQL
```

Các endpoint này có đặc điểm **đọc nhiều, dữ liệu dùng chung giữa nhiều user, kết quả có thể tái tạo từ PostgreSQL**. Đây là loại workload hợp lý để cache.

V8 đưa Redis vào đúng vị trí đó:

```text
HTTP request
     ↓
CatalogQueryService proxy
     ↓
Spring Cache
  ┌──┴───────────────────────────────┐
  │ HIT                              │ MISS
  ▼                                  ▼
Redis                         CatalogQueryService thật
  │                                  ↓
  │                               PostgreSQL
  │                                  ↓
  └──────────── return DTO ◀──── Redis PUT
```

Redis **không** trở thành source of truth.

---

## 2. Những thứ được cache

### 2.1 Search page

Cache name:

```text
catalog-search-v1
```

Bao gồm toàn bộ query identity:

```text
q
collection
minPrice
maxPrice
page
size
sort
```

TTL mặc định:

```text
45 giây
```

Search sinh nhiều combination key nhất nên TTL ngắn nhất.

### 2.2 Product detail

Cache name:

```text
catalog-product-v1
```

Key:

```text
slug
```

TTL mặc định:

```text
2 phút
```

### 2.3 Collections

Cache name:

```text
catalog-collections-v1
```

Key cố định:

```text
all
```

TTL mặc định:

```text
10 phút
```

Collection taxonomy đổi hiếm hơn product price/status nên TTL dài hơn.

---

## 3. Những thứ tuyệt đối không cache trong V8

V8 không cache:

```text
IdentityContext
JWT / role decision
Cart
Inventory availability/reservation
Order state
Event publication registry
Payment state
```

Lý do: các dữ liệu này có consistency requirement khác Catalog read model.

Đặc biệt:

```text
Ordering checkout
      ↓
CatalogProducts.findSellableProduct(...)
      ↓
PostgreSQL trực tiếp
```

Checkout V5 **không** đi qua `CatalogQueryService`, vì vậy không tin giá/status trong Redis.

Ví dụ:

```text
12:00:00  Product detail Redis = 1.490.000
12:00:30  Merchant đổi PostgreSQL = 1.690.000
12:00:31  UI có thể vẫn nhìn 1.490.000 trong TTL
12:00:32  Checkout đọc PostgreSQL = 1.690.000
          → price mismatch → checkout từ chối / yêu cầu refresh
```

Storefront cache có thể eventual-consistent trong một cửa sổ ngắn nhưng transaction price vẫn strong-consistent với PostgreSQL.

---

## 4. Cache key của search

Không dùng trực tiếp:

```text
CatalogQuery.toString()
```

và cũng không đẩy raw search text vào Redis key.

`CatalogSearchCacheKeyGenerator` tạo canonical form:

```text
q=moon|collection=print-editions|min=600000|max=800000|page=0|size=12|sort=PRICE_ASC
```

sau đó SHA-256:

```text
0f....<64 hex chars>
```

### Canonicalization

```text
" Moon "      == "moon"        (search DB vốn case-insensitive)
690000.0      == 690000.00      (BigDecimal scale không đổi semantics)
page=0        != page=1
NEWEST        != PRICE_ASC
```

Mục tiêu của hash ở đây **không phải mã hóa bí mật**. Nó giúp:

- key có kích thước cố định;
- không lưu raw user search text trong keyspace;
- equivalent query hit cùng entry;
- tránh phụ thuộc format `record.toString()`.

---

## 5. Keyspace Redis

Prefix mặc định:

```text
relic:v8:
```

Ví dụ:

```text
relic:v8:catalog-product-v1::obsidian-relay-model
relic:v8:catalog-search-v1::<sha256>
relic:v8:catalog-collections-v1::all
```

Hai lớp versioning được dùng có chủ đích:

```text
relic:v8:                # release/keyspace generation
catalog-product-v1       # value contract generation
```

Nếu V10 đổi DTO/serializer không tương thích, có thể chuyển sang:

```text
catalog-product-v2
```

và để V1 tự hết TTL. Cache là derived data nên không cần migration phức tạp như PostgreSQL.

---

## 6. JSON serialization

Spring Redis cache mặc định có thể dùng Java serialization. V8 dùng **typed Jackson 3 serializer riêng cho từng cache**:

```text
catalog-search-v1       -> JacksonJsonRedisSerializer<CatalogPage>
catalog-product-v1      -> JacksonJsonRedisSerializer<ProductSummary>
catalog-collections-v1  -> JacksonJsonRedisSerializer<List<CollectionSummary>>
```

Lợi ích:

- DTO record không cần `implements Serializable`;
- Redis value là JSON nên quan sát/debug được;
- không gắn application DTO vào Java native serialization contract;
- không cần permissive polymorphic/default typing chỉ để biết runtime type;
- cache name đã xác định value contract nên deserialize theo type cụ thể an toàn và rõ hơn.

Cache value vẫn là internal implementation detail; không được coi JSON trong Redis là public API.

---

## 7. Redis outage: fail-open

Catalog cache là **accelerator**.

Do đó V8 dùng:

```text
LoggingCacheErrorHandler
```

Semantics:

```text
Redis GET lỗi
   ↓ log warning
coi như cache MISS
   ↓
PostgreSQL

Redis PUT lỗi
   ↓ log warning
request hiện tại vẫn trả data DB
chỉ mất cache hit cho request sau
```

Điều này rất khác distributed lock/session/rate-limit.

**Không được copy fail-open policy này sang security hoặc concurrency primitive.**

Timeout Redis local cũng được giữ ngắn:

```text
connect-timeout = 500ms
read-timeout    = 750ms
```

Mục đích: cache chết không được giữ request chờ vài giây trước khi fallback DB.

---

## 8. Docker Redis local

`infra/docker-compose.yml` chạy:

```text
redis:8.2-alpine
```

V8 cố ý:

```text
RDB persistence = off
AOF persistence = off
volume           = none
maxmemory        = 128mb
policy           = allkeys-lru
```

Vì:

```text
restart Redis
   ↓
cache trắng
   ↓
request đầu MISS
   ↓
PostgreSQL
   ↓
cache warm lại
```

Nếu restart Redis làm mất business data thì kiến trúc đã dùng cache sai vai trò.

### Start infra

Từ `infra/`:

```bash
docker compose --env-file .env.example up -d
```

Kiểm tra:

```bash
docker compose ps
```

Redis CLI:

```bash
docker exec -it relic-redis redis-cli -a relic_dev_cache_password
```

Sau đó:

```redis
PING
SCAN 0 MATCH relic:v8:* COUNT 100
TTL "relic:v8:catalog-product-v1::obsidian-relay-model"
GET "relic:v8:catalog-product-v1::obsidian-relay-model"
```

Không dùng `KEYS *` trong production dataset lớn; `SCAN` an toàn hơn cho quan sát keyspace.

---

## 9. Test strategy

### Suite bình thường

`application-test.yml`:

```yaml
spring:
  cache:
    type: none
```

Lý do: Catalog/Ordering/Identity integration test không nên bỗng phụ thuộc Redis nếu mục tiêu test không liên quan cache.

### Redis integration test riêng

`CatalogRedisCacheIntegrationTest` override:

```text
spring.cache.type=redis
```

và chạy đồng thời:

```text
PostgreSQL Testcontainer
Redis Testcontainer
```

Test chứng minh:

1. first read materialize Redis JSON;
2. Redis key có TTL thật;
3. DB đổi trực tiếp nhưng cache HIT trả snapshot cũ;
4. eviction khiến request quay về PostgreSQL;
5. equivalent search query sinh một canonical SHA-256 key;
6. collection nằm namespace riêng và typed serializer trả đúng `CollectionSummary`;
7. `CatalogProducts` dùng cho transaction bỏ qua stale UI cache và đọc giá hiện tại từ PostgreSQL.

`RedisTestcontainersConfiguration` dùng:

```java
@ServiceConnection(name = "redis")
GenericContainer<?> redis
```

Spring Boot tự đưa host/port container vào Data Redis connection.

### Redis outage integration test

`CatalogRedisFailOpenIntegrationTest` cố ý **không** chạy Redis container. Nó bật Redis cache nhưng trỏ tới một endpoint local không có service và đặt timeout ngắn.

Test chứng minh:

```text
Redis GET lỗi
   ↓
CacheErrorHandler bỏ qua lỗi
   ↓
PostgreSQL vẫn trả data
   ↓
Redis PUT lỗi cũng không làm request fail
```

Sau lần đọc đầu, test sửa trực tiếp giá trong PostgreSQL rồi gọi lại. Kết quả mới phải được trả về, chứng minh request thực sự fallback DB chứ không dựa vào một cache cục bộ khác.

### Unit test config/key

- `CatalogSearchCacheKeyGeneratorTest`: chứng minh case/BigDecimal scale tương đương dùng cùng key, nhưng page/sort khác nhau tạo key khác.
- `CatalogCachePropertiesTest`: chứng minh default TTL/prefix, normalize prefix và reject TTL không dương.

---

## 10. Invalidation hiện tại và V9

V8 chưa có Catalog command/admin API chính thức để sửa product.

Vì vậy V8 **không bịa một write flow chỉ để demo `@CacheEvict`**. Hiện freshness được bảo đảm bằng TTL.

Khi V9 thêm Merchant/Admin catalog management, write flow phải có invalidation policy rõ ràng:

```text
Product update transaction
      ↓ COMMIT thành công
Evict product detail(slug)
Clear affected search caches
```

Không được evict trước commit vì transaction có thể rollback.

Collection mutation tương tự:

```text
clear collections
clear searches
```

Nếu traffic/search keyspace lớn hơn nữa, thay vì clear toàn search cache có thể chuyển sang version/generation key hoặc event-driven invalidation. V8 chưa cần complexity đó.

---

## 11. Vì sao không cache `CatalogProducts` public contract?

`CatalogProducts` được Cart/Ordering dùng để lấy sellable snapshot và revalidate product.

Cache nó sẽ làm boundary sau trở nên nguy hiểm:

```text
CatalogProducts cached
       ↓
Ordering checkout
       ↓
stale price/status
```

V8 vì vậy chỉ cache **public read model phục vụ UI**, không cache **business verification contract**.

Đây là ranh giới quan trọng nhất của V8.

---

## 12. Bản đồ file V8 cho người mới đọc repo

Đọc theo thứ tự này sẽ dễ hiểu nhất:

```text
1. catalog/application/CatalogQueryService.java
   -> thấy use-case nào được @Cacheable và boundary UI cache.

2. catalog/application/CatalogCacheNames.java
   -> thấy namespace/version của từng cache.

3. catalog/infrastructure/cache/CatalogSearchCacheKeyGenerator.java
   -> thấy cách search input được canonicalize + SHA-256.

4. catalog/infrastructure/cache/CatalogCacheProperties.java
   -> thấy TTL/prefix là operational policy và được validate ra sao.

5. catalog/infrastructure/cache/CatalogRedisCacheConfiguration.java
   -> thấy RedisCacheManager, serializer, TTL và fail-open policy nối lại với nhau.

6. application.yml
   -> thấy Redis host/port/password/timeout và TTL override bằng env.

7. infra/docker-compose.yml
   -> thấy Redis local không persistence, maxmemory 128MB, allkeys-lru.

8. CatalogRedisCacheIntegrationTest.java
   -> chứng minh HIT/MISS/TTL/JSON/eviction/canonical key và transaction boundary.

9. CatalogRedisFailOpenIntegrationTest.java
   -> chứng minh Redis chết vẫn đọc PostgreSQL được.

10. CatalogCachePropertiesTest.java + CatalogSearchCacheKeyGeneratorTest.java
    -> unit test các rule nhỏ, nhanh, deterministic.
```

### Acceptance checklist V8

V8 chỉ nên được coi là xong khi teammate giải thích được các câu sau mà không đọc thuộc lòng:

- Redis đang cache **read model nào**, và vì sao đúng workload?
- Vì sao `CatalogProducts` không được cache?
- Search key gồm những field nào và vì sao cần canonicalization?
- Vì sao cache value là DTO record chứ không phải JPA entity?
- Vì sao collection cần typed `List<CollectionSummary>` serializer?
- Khi Redis chết, request đi theo đường nào?
- TTL của search/product/collections khác nhau vì lý do gì?
- Vì sao local Redis cố ý không persistence?
- V9 có write command thì invalidation phải xảy ra trước hay sau commit?

Nếu trả lời được các câu này và test xanh thì implementation không chỉ “chạy được Redis” mà còn đúng boundary kiến trúc của RELIC.
