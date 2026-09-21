package com.relic.cart;

import com.relic.cart.domain.Cart;
import com.relic.cart.domain.CartProductSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit test nhanh cho invariant trong aggregate, không cần Spring/Docker. */
class CartDomainTest {

    @Test
    void addingSameProductMergesQuantityAndRefreshesSnapshot() {
        var ownerId = UUID.randomUUID();
        var productId = UUID.randomUUID();
        var cart = Cart.activeFor(ownerId);

        cart.add(product(productId, "100.00"), 2);
        cart.add(product(productId, "125.00"), 3);

        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().getFirst().getQuantity()).isEqualTo(5);
        assertThat(cart.getItems().getFirst().getUnitPrice()).isEqualByComparingTo("125.00");
        assertThat(cart.getItems().getFirst().lineTotal()).isEqualByComparingTo("625.00");
    }

    @Test
    void quantityCannotExceedPerProductLimit() {
        var productId = UUID.randomUUID();
        var cart = Cart.activeFor(UUID.randomUUID());
        cart.add(product(productId, "10.00"), 99);

        assertThatThrownBy(() -> cart.add(product(productId, "10.00"), 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("quantity must be <= 99");
    }

    private static CartProductSnapshot product(UUID id, String price) {
        return new CartProductSnapshot(
                id,
                "product-" + id,
                "Test Product",
                new BigDecimal(price),
                "VND"
        );
    }
}
