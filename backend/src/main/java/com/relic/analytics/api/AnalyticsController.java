package com.relic.analytics.api;

import com.relic.analytics.application.AnalyticsQuery;
import com.relic.analytics.application.AnalyticsViewService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class AnalyticsController {
    private final AnalyticsQuery query;
    private final AnalyticsViewService views;
    public AnalyticsController(AnalyticsQuery query, AnalyticsViewService views) { this.query=query; this.views=views; }

    @GetMapping("/analytics/trending")
    public List<AnalyticsQuery.Ranked> trending(@RequestParam(defaultValue="TRENDING") AnalyticsQuery.Sort sort,
                                               @RequestParam(defaultValue="8") int limit) {
        if (limit<1 || limit>20) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"limit phải trong khoảng 1-20");
        return query.ranking(sort,limit);
    }
    @PostMapping("/analytics/views/{productId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void view(@PathVariable UUID productId) { views.record(productId); }

    @GetMapping("/admin/analytics")
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public AnalyticsQuery.Dashboard admin() { return query.dashboard(); }
}
