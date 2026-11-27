package com.relic.analytics.application;

import com.relic.analytics.infrastructure.AnalyticsOutbox;
import com.relic.ordering.events.ConfirmedProductUnits;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Ghi outbox ngay trong transaction xác nhận; tuyệt đối không kết nối broker ở listener này. */
@Component
@ConditionalOnProperty(name="relic.analytics.enabled", havingValue="true")
public class ConfirmedUnitsListener {
    private final AnalyticsOutbox outbox;
    public ConfirmedUnitsListener(AnalyticsOutbox outbox) { this.outbox = outbox; }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(ConfirmedProductUnits event) {
        outbox.enqueue(AnalyticsEvent.confirmed(event.orderId(), event.productId(), event.quantity(), event.occurredAt()));
    }
}
