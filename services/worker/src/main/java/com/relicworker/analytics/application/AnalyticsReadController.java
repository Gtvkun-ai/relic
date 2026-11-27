package com.relicworker.analytics.application;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.time.Duration;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@RestController
@Profile("analytics")
@RequestMapping("/internal/v1/analytics")
public class AnalyticsReadController {
    private final JdbcTemplate jdbc;
    public AnalyticsReadController(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public enum Sort { TRENDING,BEST_SELLING }
    public record Counts(UUID id,long views,long units) {}
    public record Totals(long views,long units,long rejected) {}
    private static void validate(Instant from,Instant to) {
        if (!from.isBefore(to) || Duration.between(from,to).compareTo(Duration.ofDays(7))>0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    @GetMapping("/rank") public List<Counts> rank(@RequestParam Sort sort,@RequestParam Instant from,@RequestParam Instant to,@RequestParam int page) {
        validate(from,to);
        if (page<0 || page>=100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // Core sở hữu Catalog nên worker chỉ trả opaque ID và số liệu, không join bảng products.
        String order=sort==Sort.BEST_SELLING?"units desc, views desc":"(views+5*units) desc, units desc, views desc";
        return jdbc.query("""
                with counts as (select product_id,count(*) filter(where event_type='PRODUCT_VIEWED') as views,
                coalesce(sum(quantity) filter(where event_type='PRODUCT_CONFIRMED'),0) as units
                from analytics_events where occurred_at>=? and occurred_at<? group by product_id)
                select product_id,views,units from counts order by %s,product_id limit 100 offset ?
                """.formatted(order),(rs,n)->new Counts(rs.getObject(1,UUID.class),rs.getLong(2),rs.getLong(3)),Timestamp.from(from),Timestamp.from(to),page*100);
    }
    @GetMapping("/totals") public Totals totals(@RequestParam Instant from,@RequestParam Instant to) {
        validate(from,to);
        var counts=jdbc.queryForObject("""
                select count(*) filter(where event_type='PRODUCT_VIEWED'),coalesce(sum(quantity) filter(where event_type='PRODUCT_CONFIRMED'),0)
                from analytics_events where occurred_at>=? and occurred_at<?
                """,(rs,n)->new long[]{rs.getLong(1),rs.getLong(2)},Timestamp.from(from),Timestamp.from(to));
        return new Totals(counts[0],counts[1],jdbc.queryForObject("select count(*) from analytics_rejected_records",Long.class));
    }
}
