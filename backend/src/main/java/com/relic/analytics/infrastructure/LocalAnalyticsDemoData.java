package com.relic.analytics.infrastructure;

import com.relic.catalog.CatalogProducts;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Tạo dữ liệu thống kê lượt xem/đơn mẫu một lần cho môi trường local demo. */
@Component
@Profile("local & !microservices")
public class LocalAnalyticsDemoData {

    private record SeedMetric(String slug, int views, int confirmedUnits) {}

    private static final List<SeedMetric> DEMO_METRICS = List.of(
            new SeedMetric("mondo-adventure-time-marceline-bubblegum", 42, 9),
            new SeedMetric("mondo-tmnt-michelangelo-timed-edition", 35, 8),
            new SeedMetric("godzilla-minus-one-poster", 68, 6),
            new SeedMetric("mondo-galactus-comic-deco", 29, 5),
            new SeedMetric("mondo-gargoyles-goliath-limited-edition", 24, 5),
            new SeedMetric("street-fighter-poster", 38, 4),
            new SeedMetric("godzilla-hedorah-soft-vinyl-set", 21, 3),
            new SeedMetric("batman-two-face-figure-limited", 19, 2),
            new SeedMetric("harley-quinn-poison-ivy-figure-set", 15, 2),
            new SeedMetric("adventure-time-poster-timed-edition", 31, 1)
    );

    private final CatalogProducts catalog;
    private final JdbcTemplate jdbc;

    public LocalAnalyticsDemoData(CatalogProducts catalog, JdbcTemplate jdbc) {
        this.catalog = catalog;
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        var activeIds = catalog.listActiveEditions().stream()
                .map(CatalogProducts.ProductReference::id)
                .toList();
        if (activeIds.isEmpty()) {
            return;
        }

        var activeBySlug = catalog.findActiveSummaries(activeIds).stream()
                .collect(Collectors.toMap(CatalogProducts.RankedProduct::slug, Function.identity(), (a, b) -> a));
        if (activeBySlug.isEmpty()) {
            return;
        }

        if (hasRecentActiveEvents(activeBySlug)) {
            return;
        }

        Instant now = Instant.now();
        var batchArgs = new ArrayList<Object[]>();
        for (var metric : DEMO_METRICS) {
            var product = activeBySlug.get(metric.slug());
            if (product == null) {
                continue;
            }
            for (int i = 0; i < metric.views(); i++) {
                Instant occurredAt = now.minus(3L + (i * 3L) % 120L, ChronoUnit.HOURS);
                UUID eventId = deterministicId("demo-view:" + product.id() + ":" + i);
                batchArgs.add(new Object[]{eventId, product.id(), "PRODUCT_VIEWED", 1, Timestamp.from(occurredAt)});
            }
            int remainingUnits = metric.confirmedUnits();
            int orderIndex = 0;
            while (remainingUnits > 0) {
                int qty = Math.min(remainingUnits, (orderIndex % 2) + 1);
                Instant occurredAt = now.minus(4L + (orderIndex * 11L) % 108L, ChronoUnit.HOURS);
                UUID eventId = deterministicId("demo-confirmed:" + product.id() + ":" + orderIndex);
                batchArgs.add(new Object[]{eventId, product.id(), "PRODUCT_CONFIRMED", qty, Timestamp.from(occurredAt)});
                remainingUnits -= qty;
                orderIndex++;
            }
        }

        if (!batchArgs.isEmpty()) {
            jdbc.batchUpdate("""
                    insert into analytics_events(event_id, product_id, event_type, quantity, occurred_at)
                    values (?, ?, ?, ?, ?) on conflict(event_id) do nothing
                    """, batchArgs);
        }
    }

    private boolean hasRecentActiveEvents(Map<String, CatalogProducts.RankedProduct> activeBySlug) {
        var ids = activeBySlug.values().stream().map(CatalogProducts.RankedProduct::id).toList();
        var placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        var params = new ArrayList<Object>(ids.size() + 1);
        params.add(Timestamp.from(Instant.now().minus(7, ChronoUnit.DAYS)));
        params.addAll(ids);
        Integer existing = jdbc.queryForObject(
                "select count(*) from analytics_events where occurred_at >= ? and product_id in (" + placeholders + ")",
                Integer.class,
                params.toArray()
        );
        return existing != null && existing > 0;
    }

    private static UUID deterministicId(String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }
}
