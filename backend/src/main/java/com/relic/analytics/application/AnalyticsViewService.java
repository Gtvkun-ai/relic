package com.relic.analytics.application;

import com.relic.analytics.infrastructure.AnalyticsOutbox;
import com.relic.catalog.CatalogProducts;
import com.relic.identity.IdentityContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

@Service
public class AnalyticsViewService {
    private final AnalyticsOutbox outbox;
    private final IdentityContext identity;
    private final CatalogProducts catalog;
    private final boolean enabled;
    public AnalyticsViewService(AnalyticsOutbox outbox, IdentityContext identity, CatalogProducts catalog,
                                @Value("${relic.analytics.enabled:false}") boolean enabled) {
        this.outbox = outbox; this.identity = identity; this.catalog = catalog; this.enabled = enabled;
    }
    @PreAuthorize("hasRole('CUSTOMER')")
    @Transactional
    public void record(UUID productId) {
        if (!enabled) return;
        if (catalog.findActiveProduct(productId).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        // Không nhận userId, event type, quantity hay timestamp do frontend khai báo.
        outbox.enqueue(AnalyticsEvent.view(identity.requireCurrentActor().userId(),productId,Instant.now()));
    }
}
