package com.relic.notification;

import com.relic.notification.application.NoticeEvent;
import com.relic.notification.application.NotificationIntentType;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class NoticeEventTest {
    @Test void wireRoundTripKeepsIdentity() {
        var e = new NoticeEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), NotificationIntentType.ORDER_CONFIRMED, Instant.now());
        assertThat(NoticeEvent.decode(e.encode())).isEqualTo(e);
    }
    @Test void invalidPayloadIsRejected() {
        assertThatThrownBy(() -> NoticeEvent.decode("invalid")).isInstanceOf(IllegalArgumentException.class);
    }
}
