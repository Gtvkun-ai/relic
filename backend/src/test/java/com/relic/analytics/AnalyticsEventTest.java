package com.relic.analytics;

import com.relic.analytics.application.AnalyticsEvent;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class AnalyticsEventTest {
    @Test void viewIdDeduplicatesByVietnamDayNotUtcDay() {
        var actor=UUID.randomUUID(); var product=UUID.randomUUID();
        var before=Instant.parse("2026-11-26T16:59:59Z");
        var e=AnalyticsEvent.view(actor,product,before);
        assertThat(AnalyticsEvent.view(actor,product,before.minusSeconds(300)).eventId()).isEqualTo(e.eventId());
        assertThat(AnalyticsEvent.view(actor,product,before.plusSeconds(1)).eventId()).isNotEqualTo(e.eventId());
        assertThat(AnalyticsEvent.view(UUID.randomUUID(),product,before).eventId()).isNotEqualTo(e.eventId());
        assertThat(e.encode()).doesNotContain(actor.toString());
    }
    @Test void purchaseIdStableAndWireRejectsMalformedEvents() {
        var order=UUID.randomUUID(); var product=UUID.randomUUID(); var now=Instant.now();
        var e=AnalyticsEvent.confirmed(order,product,3,now);
        assertThat(AnalyticsEvent.decode(e.encode())).isEqualTo(e);
        assertThat(AnalyticsEvent.confirmed(order,product,3,now.plusSeconds(1)).eventId()).isEqualTo(e.eventId());
        assertThat(e.encode()).doesNotContain(order.toString());
        assertThatThrownBy(() -> AnalyticsEvent.decode(e.encode().replace("v1|","v2|"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnalyticsEvent.decode(e.encode().replace("|3|","|0|"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnalyticsEvent.decode(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
