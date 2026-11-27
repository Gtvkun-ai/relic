package com.relic.catalog;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;

class LimitedEditionPolicyTest {
    @Test void openingIsInclusiveAndClosingIsExclusive() {
        var open = Instant.parse("2026-11-27T00:00:00Z");
        var close = open.plusSeconds(60);
        var p = new LimitedEditions.Policy(100,2,open,close,true);
        assertThat(p.canCheckout(open.minusNanos(1))).isFalse();
        assertThat(p.canCheckout(open)).isTrue();
        assertThat(p.canCheckout(close.minusNanos(1))).isTrue();
        assertThat(p.canCheckout(close)).isFalse();
    }
}
