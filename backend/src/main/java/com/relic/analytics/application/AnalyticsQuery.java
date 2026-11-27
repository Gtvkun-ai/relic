package com.relic.analytics.application;

import com.relic.catalog.CatalogProducts;
import com.relic.config.InternalServiceClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.client.RestClient;
import io.micrometer.core.instrument.MeterRegistry;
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
    public record Counts(UUID id,long views,long units) {}
    public record Totals(long views,long units,long rejected) {}
    private final InternalServiceClient remote;
    private final JdbcTemplate jdbc;
    private final CatalogProducts catalog;
    private final boolean enabled;
    public AnalyticsQuery(JdbcTemplate jdbc, CatalogProducts catalog, @Value("${relic.analytics.enabled:false}") boolean enabled,
            @Value("${relic.services.split:false}") boolean split,
            @Value("${relic.services.analytics-url:}") String url,
            @Value("${relic.services.analytics-token:}") String token,
            ObjectProvider<RestClient.Builder> builders, ObjectProvider<MeterRegistry> meters) {
        this.jdbc=jdbc; this.catalog=catalog; this.enabled=enabled;
        this.remote=split ? new InternalServiceClient(url,token,builders.getIfAvailable(RestClient::builder),meters.getIfAvailable(),"analytics") : null;
    }
    public List<Ranked> ranking(Sort sort, int limit) {
        Instant to = Instant.now();
        return rank(sort, limit, to.minus(7,ChronoUnit.DAYS), to);
    }
    private List<Ranked> rank(Sort sort,int limit,Instant from,Instant to) {
        if (remote != null) {
            var result = new ArrayList<Ranked>();
            // Giới hạn tối đa 100 trang để không giữ request vô hạn nếu dữ liệu thay đổi liên tục.
            long deadline=System.nanoTime()+java.time.Duration.ofSeconds(5).toNanos();
            for (int page=0; page<100 && result.size()<limit; page++) {
                if (System.nanoTime()>deadline) throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Analytics query vượt thời gian cho phép");
                var rows = remote.get("/internal/v1/analytics/rank?sort={sort}&from={from}&to={to}&page={page}",
                        Counts[].class,sort,from,to,page);
                enrich(List.of(rows),sort,limit,result);
                if (rows.length<100 || result.size()==limit) return List.copyOf(result);
            }
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Analytics query vượt giới hạn phân trang");
        }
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
            enrich(batch,sort,limit,result);
        }
        return List.copyOf(result);
    }
    private void enrich(List<Counts> batch,Sort sort,int limit,List<Ranked> result) {
        if (batch.isEmpty()) return;
        var active = catalog.findActiveSummaries(batch.stream().map(Counts::id).toList()).stream()
                .collect(Collectors.toMap(CatalogProducts.RankedProduct::id,Function.identity()));
        for (var row : batch) {
            var product = active.get(row.id());
            if (product==null || (sort==Sort.BEST_SELLING && row.units()==0)) continue;
            result.add(new Ranked(row.id(),product.slug(),product.name(),row.views(),row.units(),row.views()+5*row.units()));
            if (result.size()==limit) break;
        }
    }
    public Dashboard dashboard() {
        Instant to=Instant.now(), from=to.minus(7,ChronoUnit.DAYS);
        if (remote != null) {
            var totals=remote.get("/internal/v1/analytics/totals?from={from}&to={to}",Totals.class,from,to);
            long pending=jdbc.queryForObject("select count(*) from analytics_outbox where published_at is null",Long.class);
            return new Dashboard(from,to,totals.views(),totals.units(),pending,totals.rejected(),enabled,rank(Sort.TRENDING,20,from,to));
        }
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
