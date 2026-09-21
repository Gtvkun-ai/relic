package com.relic.cart.application;

import com.relic.cart.CartOperationException;
import com.relic.cart.CartOperations;
import com.relic.cart.domain.Cart;
import com.relic.cart.domain.CartStatus;
import com.relic.cart.infrastructure.CartRepository;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Adapter công khai cho Ordering nhưng implementation vẫn nằm kín trong Cart.
 *
 * <p>Các method dùng REQUIRED transaction mặc định. Khi được gọi từ checkout của Ordering,
 * chúng tham gia cùng transaction PostgreSQL nên reserve/order/cart status cùng commit hoặc cùng rollback.</p>
 */
@Component
class CartOperationsAdapter implements CartOperations {

    private final CartRepository carts;

    CartOperationsAdapter(CartRepository carts) {
        this.carts = carts;
    }

    @Override
    @Transactional(readOnly = true)
    public CartCheckoutSnapshot requireActiveCart(UUID ownerId) {
        var cart = carts.findByOwnerIdAndStatus(ownerId, CartStatus.ACTIVE)
                .orElseThrow(() -> CartOperationException.activeCartNotFound(ownerId));
        return snapshot(cart);
    }

    @Override
    @Transactional
    public void markCheckedOut(UUID ownerId, UUID cartId) {
        var cart = carts.findByIdAndOwnerIdAndStatus(cartId, ownerId, CartStatus.ACTIVE)
                .orElseThrow(() -> CartOperationException.alreadyCheckedOut(cartId));

        try {
            cart.checkout();
            // Flush ngay để optimistic lock/unique invariant fail bên trong transaction checkout.
            carts.saveAndFlush(cart);
        } catch (OptimisticLockingFailureException concurrentWrite) {
            throw CartOperationException.concurrentModification(cartId, concurrentWrite);
        }
    }

    private static CartCheckoutSnapshot snapshot(Cart cart) {
        var items = cart.getItems().stream()
                .map(item -> new Item(
                        item.getProductId(),
                        item.getProductSlug(),
                        item.getProductName(),
                        item.getUnitPrice(),
                        item.getCurrency(),
                        item.getQuantity()
                ))
                .toList();
        return new CartCheckoutSnapshot(cart.getId(), cart.getVersion(), items);
    }
}
