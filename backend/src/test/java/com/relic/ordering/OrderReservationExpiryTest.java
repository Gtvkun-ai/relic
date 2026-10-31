package com.relic.ordering;

import com.relic.ordering.domain.Order;
import com.relic.ordering.domain.OrderLineSnapshot;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

/** P0: không giữ hàng vĩnh viễn khi khách chưa mở VNPay. */
class OrderReservationExpiryTest {
    private Order sample() {
        return Order.place(UUID.randomUUID(), UUID.randomUUID(), List.of(new OrderLineSnapshot(
                UUID.randomUUID(), "collectible", "Limited Collectible", BigDecimal.valueOf(100000), "VND", 1)));
    }
    private void expire(Order order) throws Exception {
        Field field = Order.class.getDeclaredField("reservationExpiresAt");
        field.setAccessible(true);
        field.set(order, Instant.now().minusSeconds(60));
    }

    @Test void newOrderHasReservationExpiryFifteenMinutesLater() {
        var before = Instant.now().plusSeconds(890);
        var order = sample();
        assertThat(order.getReservationExpiresAt()).isAfter(before);
        assertThat(order.isUnpaidReservationExpired(Instant.now())).isFalse();
    }

    @Test void expiredOrderCannotBeginProviderPayment() throws Exception {
        var order = sample(); expire(order);
        assertThat(order.isUnpaidReservationExpired(Instant.now())).isTrue();
        assertThatThrownBy(order::beginOnlinePayment).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("expired");
    }

    @Test void startedPaymentMustNotBeAutomaticallyReleasedWithoutReconciliation() throws Exception {
        var order = sample();
        order.beginOnlinePayment(); expire(order);
        assertThat(order.isUnpaidReservationExpired(Instant.now())).isFalse();
        assertThatThrownBy(order::beginOnlinePayment).isInstanceOf(IllegalStateException.class);
    }
}
