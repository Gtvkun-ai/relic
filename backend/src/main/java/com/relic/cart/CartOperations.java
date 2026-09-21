package com.relic.cart;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Public contract tối thiểu để Ordering checkout một cart mà không import entity/repository nội bộ.
 *
 * <p>Ordering được phép biết snapshot giao dịch của cart, nhưng không được tự sửa bảng carts/cart_items.</p>
 */
public interface CartOperations {

    CartCheckoutSnapshot requireActiveCart(UUID ownerId);

    void markCheckedOut(UUID ownerId, UUID cartId);

    record CartCheckoutSnapshot(
            UUID cartId,
            long version,
            List<Item> items
    ) {
        public CartCheckoutSnapshot {
            items = List.copyOf(items);
        }

        public boolean isEmpty() {
            return items.isEmpty();
        }
    }

    record Item(
            UUID productId,
            String slug,
            String name,
            BigDecimal unitPrice,
            String currency,
            int quantity
    ) {
    }
}
