# ADR-0008 — Redis chỉ cache Catalog read model

- Status: Accepted
- Version: V8
- Date: 2026-09-21

## Context

Sau V7, RELIC đã có Catalog query thật, PostgreSQL integration test, Cart/Ordering transaction, persistent domain event publication và RabbitMQ externalization.

Catalog public endpoints là workload đọc nhiều và cùng kết quả cho nhiều user:

```text
GET /api/v1/products
GET /api/v1/products/{slug}
GET /api/v1/collections
```

Đây là thời điểm Redis có use-case thật. Tuy nhiên đưa cache vào sai boundary có thể làm stale price/status lọt vào checkout.

## Decision 1 — dùng Spring Cache + Redis, không gọi RedisTemplate trong application service

`CatalogQueryService` khai báo `@Cacheable`.

Redis connection, TTL, JSON serializer, key prefix và error policy nằm ở `catalog.infrastructure.cache`.

Mục tiêu là cache provider có thể thay đổi mà query use-case không phải viết manual GET/SET plumbing.

## Decision 2 — chỉ cache read model UI

Cache:

```text
catalog-search-v1
catalog-product-v1
catalog-collections-v1
```

Không cache:

```text
CatalogProducts
Inventory
Cart
Ordering
Identity authorization
```

Ordering tiếp tục revalidate Catalog qua PostgreSQL-backed `CatalogProducts`.

## Decision 3 — TTL khác nhau theo dữ liệu

Default:

```text
search      45s
product     2m
collections 10m
```

TTL là operational policy và có thể override qua environment.

## Decision 4 — canonical search key + SHA-256

Search key bao gồm toàn bộ filter/page/sort. Input có cùng semantics được canonicalize trước khi hash.

Mục tiêu là tránh duplicate key do case/BigDecimal scale và tránh raw user query dài trong Redis keyspace.

## Decision 5 — Redis cache fail-open

PostgreSQL là source of truth. Redis outage không được làm public catalog outage.

`LoggingCacheErrorHandler` bỏ qua cache provider exception sau khi log warning; query rơi về PostgreSQL.

Quyết định này CHỈ áp dụng cho derived cache. Không mặc định áp dụng cho lock/session/security state.

## Decision 6 — JSON value + versioned namespace

Mỗi cache dùng `JacksonJsonRedisSerializer` typed theo đúng read-model (`CatalogPage`, `ProductSummary`, `List<CollectionSummary>`), không dùng Java native serialization và không cần permissive default typing.

Keyspace:

```text
relic:v8:<cache-name>::<key>
```

Cache name có `-v1`. Khi contract không tương thích có thể bump version và để key cũ expire.

## Decision 7 — Redis local không persistence

Local Redis tắt RDB/AOF, không mount volume và giới hạn 128 MB + `allkeys-lru`.

Nếu cache restart, RELIC phải warm lại từ PostgreSQL. Đây là test kiến trúc tự nhiên cho nguyên tắc "cache không phải source of truth".

## Decision 8 — chưa thêm invalidation write flow giả

V8 chưa có Merchant/Admin Catalog command chính thức. Do đó freshness hiện tại dựa trên TTL.

V9 khi thêm mutation phải evict **sau commit**:

```text
product changed -> evict detail + affected searches
collection changed -> clear collections + affected searches
```

Không evict trước commit.

## Consequences

### Positive

- giảm repeated PostgreSQL query cho public Catalog;
- Redis outage degrade performance thay vì phá correctness;
- checkout không phụ thuộc stale cache;
- test suite bình thường không cần Redis;
- Redis integration test riêng chứng minh cache thật.

### Trade-offs

- storefront có eventual freshness trong cửa sổ TTL;
- chưa có precise invalidation vì chưa có Catalog write use-case;
- search cache keyspace có thể lớn khi traffic/filter diversity tăng;
- fail-open có thể tạo DB load spike khi Redis chết, nên production sau này cần metric/rate/capacity planning.
