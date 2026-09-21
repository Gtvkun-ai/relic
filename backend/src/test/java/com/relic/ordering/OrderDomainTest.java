package com.relic.ordering;

import com.relic.ordering.domain.Order;
import com.relic.ordering.domain.OrderLineSnapshot;
import com.relic.ordering.domain.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderDomainTest {

    @Test
    void placeSnapshotsTotalsAndStartsPending() {
        var line = new OrderLineSnapshot(
                UUID.randomUUID(), "relic", "Relic", new BigDecimal("125.50"), "VND", 2
        );

        var order = Order.place(UUID.randomUUID(), UUID.randomUUID(), List.of(line));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_CONFIRMATION);
        assertThat(order.getSubtotal()).isEqualByComparingTo("251.00");
        assertThat(order.getItems()).hasSize(1);
    }

    @Test
    void terminalStateCannotTransitionTwice() {
        var line = new OrderLineSnapshot(
                UUID.randomUUID(), "relic", "Relic", BigDecimal.TEN, "VND", 1
        );
        var order = Order.place(UUID.randomUUID(), UUID.randomUUID(), List.of(line));

        order.confirm();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThatThrownBy(order::cancel)
                .isInstanceOf(IllegalStateException.class);
    }
}
