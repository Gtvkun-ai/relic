package com.relicworker;
import com.relicworker.security.ServiceToken;
import com.relicworker.analytics.application.AnalyticsEvent;
import com.relicworker.notification.application.NoticeEvent;
import com.relicworker.notification.application.NotificationIntentType;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class WorkerContractsTest {
    @Test void tokenMustMatchAndMustNotBeShort() {
        var t=new ServiceToken("01234567890123456789012345678901");
        assertTrue(t.accepts("01234567890123456789012345678901"));
        assertFalse(t.accepts(null)); assertFalse(t.accepts("invalid"));
        assertThrows(IllegalArgumentException.class,()->new ServiceToken("short"));
    }
    @Test void noticeWireV1IsCompatible() {
        var e=new NoticeEvent(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),NotificationIntentType.ORDER_CONFIRMED,Instant.now());
        assertEquals(e,NoticeEvent.decode(e.encode()));
        assertThrows(IllegalArgumentException.class,()->NoticeEvent.decode("invalid"));
    }
    @Test void analyticsWireV1PreservesIdempotencyKey() {
        var e=AnalyticsEvent.confirmed(UUID.randomUUID(),UUID.randomUUID(),2,Instant.now());
        assertEquals(e,AnalyticsEvent.decode(e.encode()));
        assertThrows(IllegalArgumentException.class,()->AnalyticsEvent.decode("invalid"));
    }
}
