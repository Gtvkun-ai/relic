package com.relic.cart.application;

import com.relic.cart.domain.Cart;
import com.relic.cart.domain.CartProductSnapshot;
import com.relic.cart.domain.CartStatus;
import com.relic.cart.infrastructure.CartRepository;
import com.relic.catalog.CatalogProducts;
import com.relic.identity.IdentityContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.UUID;

/**
 * Use-case layer của Cart.
 *
 * <p>Ownership không nhận từ request body/path. Owner luôn lấy từ JWT thông qua
 * IdentityContext, nên client không có trường userId để sửa thành ID của người khác.</p>
 */
@Service
@PreAuthorize("hasRole('CUSTOMER')")
public class CartService {

    private final CartRepository carts;
    private final CatalogProducts catalogProducts;
    private final IdentityContext identityContext;

    public CartService(CartRepository carts, CatalogProducts catalogProducts, IdentityContext identityContext) {
        this.carts = carts;
        this.catalogProducts = catalogProducts;
        this.identityContext = identityContext;
    }

    @Transactional(readOnly = true)
    public CartModels.CartView getCurrentCart() {
        var ownerId = currentOwnerId();
        return carts.findByOwnerIdAndStatus(ownerId, CartStatus.ACTIVE)
                .map(this::toView)
                .orElseGet(CartModels.CartView::empty);
    }

    @Transactional
    public CartModels.CartView addItem(UUID productId, int quantity) {
        validateQuantity(quantity);
        var ownerId = currentOwnerId();
        var product = requireSellable(productId);
        var cart = carts.findByOwnerIdAndStatus(ownerId, CartStatus.ACTIVE)
                .orElseGet(() -> Cart.activeFor(ownerId));

        try {
            cart.add(product, quantity);
            return toView(carts.saveAndFlush(cart));
        } catch (IllegalArgumentException invalidQuantity) {
            throw CartException.invalidQuantity(invalidQuantity.getMessage());
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException concurrentWrite) {
            // Unique active-cart index cũng bảo vệ race khi hai request đầu tiên cùng tạo cart.
            throw CartException.concurrentModification(concurrentWrite);
        }
    }

    @Transactional
    public CartModels.CartView setQuantity(UUID productId, int quantity) {
        validateQuantity(quantity);
        var cart = requireCurrentCart(productId);
        var product = requireSellable(productId);

        if (cart.getItems().stream().noneMatch(item -> item.getProductId().equals(productId))) {
            throw CartException.itemNotFound(productId);
        }

        try {
            cart.setQuantity(product, quantity);
            return toView(carts.saveAndFlush(cart));
        } catch (IllegalArgumentException invalidQuantity) {
            throw CartException.invalidQuantity(invalidQuantity.getMessage());
        } catch (OptimisticLockingFailureException concurrentWrite) {
            throw CartException.concurrentModification(concurrentWrite);
        }
    }

    @Transactional
    public CartModels.CartView removeItem(UUID productId) {
        var cart = requireCurrentCart(productId);
        if (cart.getItems().stream().noneMatch(item -> item.getProductId().equals(productId))) {
            throw CartException.itemNotFound(productId);
        }

        try {
            cart.remove(productId);
            return toView(carts.saveAndFlush(cart));
        } catch (OptimisticLockingFailureException concurrentWrite) {
            throw CartException.concurrentModification(concurrentWrite);
        }
    }

    @Transactional
    public CartModels.CartView clearCurrentCart() {
        var ownerId = currentOwnerId();
        var cart = carts.findByOwnerIdAndStatus(ownerId, CartStatus.ACTIVE).orElse(null);
        if (cart == null) {
            return CartModels.CartView.empty();
        }

        try {
            cart.clear();
            return toView(carts.saveAndFlush(cart));
        } catch (OptimisticLockingFailureException concurrentWrite) {
            throw CartException.concurrentModification(concurrentWrite);
        }
    }

    private Cart requireCurrentCart(UUID productId) {
        var ownerId = currentOwnerId();
        return carts.findByOwnerIdAndStatus(ownerId, CartStatus.ACTIVE)
                .orElseThrow(() -> CartException.itemNotFound(productId));
    }

    private UUID currentOwnerId() {
        return identityContext.requireCurrentActor().userId();
    }

    private CartProductSnapshot requireSellable(UUID productId) {
        var product = catalogProducts.findSellableProduct(productId)
                .orElseThrow(() -> CartException.productUnavailable(productId));
        return new CartProductSnapshot(
                product.id(), product.slug(), product.name(), product.price(), product.currency()
        );
    }

    private static void validateQuantity(int quantity) {
        if (quantity <= 0 || quantity > 99) {
            throw CartException.invalidQuantity("quantity must be between 1 and 99");
        }
    }

    private CartModels.CartView toView(Cart cart) {
        var totalsByCurrency = new LinkedHashMap<String, BigDecimal>();
        var items = cart.getItems().stream()
                .map(item -> {
                    totalsByCurrency.merge(item.getCurrency(), item.lineTotal(), BigDecimal::add);
                    return new CartModels.ItemView(
                            item.getProductId(),
                            item.getProductSlug(),
                            item.getProductName(),
                            item.getUnitPrice(),
                            item.getCurrency(),
                            item.getQuantity(),
                            item.lineTotal()
                    );
                })
                .toList();

        var totals = totalsByCurrency.entrySet().stream()
                .map(entry -> new CartModels.CurrencyTotal(entry.getKey(), entry.getValue()))
                .toList();
        var totalQuantity = items.stream().mapToInt(CartModels.ItemView::quantity).sum();

        return new CartModels.CartView(
                cart.getId(),
                cart.getVersion(),
                items,
                totalQuantity,
                totals,
                cart.getUpdatedAt()
        );
    }
}
