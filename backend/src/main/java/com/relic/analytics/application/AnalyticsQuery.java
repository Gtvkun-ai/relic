package com.relic.analytics.application;

import com.relic.catalog.CatalogProducts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly=true)
public class AnalyticsQuery {
    public enum Sort { TRENDING, BEST_SELLING }
    public record Ranked(UUID productId, String slug, String name, long views, long confirmedUnits, long score) {}
    public record Dashboard(Instant from, Instant to, long views, long confirmedUnits, long pendingEvents,
                            long rejectedRecords, boolean collectionEnabled, List<Ranked> top) {}
    private record Counts(UUID id,long views,long units) {}
    private final JdbcTemplate jdbc;
    private final CatalogProducts catalog;
    private final boolean enabled;
    public AnalyticsQuery(JdbcTemplate jdbc, CatalogProducts catalog, @Value("${relic.analytics.enabled:false}") boolean enabled) {
        this.jdbc=jdbc; this.catalog=catalog; this.enabled=enabled;
    }
    public List<Ranked> ranking(Sort sort, int limit) {
        Instant to = Instant.now();
        return rank(sort, limit, to.minus(7,ChronoUnit.DAYS), to);
    }
    private List<Ranked> rank(Sort sort,int limit,Instant from,Instant to) {
        // Dữ liệu đã được materialize bởi Kafka consumer. Không đọc orders hoặc sửa giá/tồn kho.
        String order = sort == Sort.BEST_SELLING ? "units desc, views desc" : "(views+5*units) desc, units desc, views desc";
        String sql = """
                with counts as (
                    select product_id,
                        count(*) filter(where event_type='PRODUCT_VIEWED') as views,
                        coalesce(sum(quantity) filter(where event_type='PRODUCT_CONFIRMED'),0) as units
                    from analytics_events where occurred_at >= ? and occurred_at < ? group by product_id
                )
                select product_id,views,units from counts order by %s, product_id
                """.formatted(order);
        // Không giới hạn trước khi lọc trạng thái: sản phẩm archive không chiếm chỗ của sản phẩm ACTIVE.
        var rows = jdbc.query(sql, (rs,n) -> new Counts(rs.getObject(1,UUID.class),rs.getLong(2),rs.getLong(3)), Timestamp.from(from),Timestamp.from(to));
        var result = new ArrayList<Ranked>();
        for (int i=0; i<rows.size() && result.size()<limit; i+=100) {
            var batch = rows.subList(i, Math.min(i+100, rows.size()));
            var active = catalog.findActiveSummaries(batch.stream().map(Counts::id).toList()).stream()
                    .collect(Collectors.toMap(CatalogProducts.RankedProduct::id,Function.identity()));
            for (var row : batch) {
                var product = active.get(row.id());
                if (product==null || (sort==Sort.BEST_SELLING && row.units()==0)) continue;
                result.add(new Ranked(row.id(),product.slug(),product.name(),row.views(),row.units(),row.views()+5*row.units()));
                if (result.size()==limit) break;
            }
        }
        return List.copyOf(result);
    }
    public Dashboard dashboard() {
        Instant to=Instant.now(), from=to.minus(7,ChronoUnit.DAYS);
        var counts = jdbc.queryForObject("""
                select count(*) filter(where event_type='PRODUCT_VIEWED'),
                coalesce(sum(quantity) filter(where event_type='PRODUCT_CONFIRMED'),0)
                from analytics_events where occurred_at>=? and occurred_at<?
                """, (rs,n) -> new long[]{rs.getLong(1),rs.getLong(2)}, Timestamp.from(from),Timestamp.from(to));
        long pending=jdbc.queryForObject("select count(*) from analytics_outbox where published_at is null",Long.class);
        long rejected=jdbc.queryForObject("select count(*) from analytics_rejected_records",Long.class);
        return new Dashboard(from,to,counts[0],counts[1],pending,rejected,enabled,rank(Sort.TRENDING,20,from,to));
    }
}
