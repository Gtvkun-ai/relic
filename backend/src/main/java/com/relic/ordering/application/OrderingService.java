package com.relic.ordering.application;

import com.relic.cart.CartOperationException;
import com.relic.cart.CartOperations;
import com.relic.catalog.CatalogProducts;
import com.relic.identity.IdentityContext;
import com.relic.inventory.InventoryOperationException;
import com.relic.inventory.InventoryOperations;
import com.relic.ordering.domain.Order;
import com.relic.ordering.domain.OrderLineSnapshot;
import com.relic.ordering.infrastructure.OrderRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrator checkout của V5.
 *
 * <p>RELIC hiện là modular monolith dùng chung PostgreSQL/transaction manager. Vì vậy Cart, Inventory và
 * Ordering có thể cùng tham gia một transaction mà vẫn giao tiếp qua public contract. Nếu bất kỳ bước nào fail,
 * reservation/order/cart status cùng rollback, tránh trạng thái nửa vời.</p>
 */
@Service
public class OrderingService {

    private final OrderRepository orders;
    private final CartOperations carts;
    private final CatalogProducts catalogProducts;
    private final InventoryOperations inventory;
    private final IdentityContext identityContext;

    public OrderingService(
            OrderRepository orders,
            CartOperations carts,
            CatalogProducts catalogProducts,
            InventoryOperations inventory,
            IdentityContext identityContext
    ) {
        this.orders = orders;
        this.carts = carts;
        this.catalogProducts = catalogProducts;
        this.inventory = inventory;
        this.identityContext = identityContext;
    }

    @Transactional
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderingModels.OrderView checkout() {
        var actor = identityContext.requireCurrentActor();
        final CartOperations.CartCheckoutSnapshot cart;
        try {
            cart = carts.requireActiveCart(actor.userId());
        } catch (CartOperationException noActiveCart) {
            // Không có active cart được coi như không có gì để checkout; không leak persistence detail ra HTTP.
            throw OrderingException.emptyCart();
        }
        if (cart.isEmpty()) {
            throw OrderingException.emptyCart();
        }

        // Revalidate Catalog ngay trước giao dịch. Cart snapshot chỉ để hiển thị, không phải cam kết giá.
        var lines = cart.items().stream()
                .map(this::revalidate)
                .toList();
        requireSingleCurrency(lines);

        try {
            // Reserve tất cả line trước khi chốt cart. Nếu line sau fail, transaction rollback line trước.
            lines.forEach(line -> inventory.reserve(line.productId(), line.quantity()));

            var order = orders.saveAndFlush(Order.place(actor.userId(), cart.cartId(), lines));
            carts.markCheckedOut(actor.userId(), cart.cartId());
            return toView(order);
        } catch (InventoryOperationException inventoryError) {
            throw mapInventory(inventoryError);
        } catch (CartOperationException cartError) {
            throw OrderingException.concurrentModification(cartError);
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException concurrentOrDuplicate) {
            // source_cart_id UNIQUE + @Version là hàng rào cuối cùng cho double checkout.
            throw OrderingException.concurrentModification(concurrentOrDuplicate);
        }
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<OrderingModels.OrderView> currentCustomersOrders() {
        var ownerId = identityContext.requireCurrentActor().userId();
        return orders.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderingModels.OrderView currentCustomersOrder(UUID orderId) {
        var ownerId = identityContext.requireCurrentActor().userId();
        return orders.findDetailedByIdAndOwnerId(orderId, ownerId)
                .map(this::toView)
                // 404 thay vì 403 để không tiết lộ order ID của user khác.
                .orElseThrow(() -> OrderingException.orderNotFound(orderId));
    }

    @Transactional
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN')")
    public OrderingModels.OrderView confirm(UUID orderId) {
        var order = loadAny(orderId);
        try {
            // Validate state trước; nếu Inventory.commit fail thì transaction rollback transition này.
            order.confirm();
            order.getItems().forEach(item -> inventory.commit(item.getProductId(), item.getQuantity()));
            return toView(orders.saveAndFlush(order));
        } catch (IllegalStateException invalidState) {
            throw OrderingException.invalidState(orderId, invalidState.getMessage());
        } catch (InventoryOperationException inventoryError) {
            throw mapInventory(inventoryError);
        } catch (OptimisticLockingFailureException concurrent) {
            throw OrderingException.concurrentModification(concurrent);
        }
    }

    @Transactional
    @PreAuthorize("hasAnyRole('CUSTOMER','MERCHANT','ADMIN')")
    public OrderingModels.OrderView cancel(UUID orderId) {
        var actor = identityContext.requireCurrentActor();
        var privileged = actor.hasRole(IdentityContext.Role.ADMIN) || actor.hasRole(IdentityContext.Role.MERCHANT);
        var order = privileged
                ? loadAny(orderId)
                : orders.findDetailedByIdAndOwnerId(orderId, actor.userId())
                        .orElseThrow(() -> OrderingException.orderNotFound(orderId));

        try {
            order.cancel();
            order.getItems().forEach(item -> inventory.release(item.getProductId(), item.getQuantity()));
            return toView(orders.saveAndFlush(order));
        } catch (IllegalStateException invalidState) {
            throw OrderingException.invalidState(orderId, invalidState.getMessage());
        } catch (InventoryOperationException inventoryError) {
            throw mapInventory(inventoryError);
        } catch (OptimisticLockingFailureException concurrent) {
            throw OrderingException.concurrentModification(concurrent);
        }
    }

    private OrderLineSnapshot revalidate(CartOperations.Item item) {
        var current = catalogProducts.findSellableProduct(item.productId())
                .orElseThrow(() -> OrderingException.productUnavailable(item.productId()));

        // Không tự động charge giá mới. User phải refresh cart/nhìn thấy giá mới rồi checkout lại.
        if (current.price().compareTo(item.unitPrice()) != 0
                || !current.currency().equalsIgnoreCase(item.currency())) {
            throw OrderingException.priceChanged(item.productId());
        }

        return new OrderLineSnapshot(
                current.id(), current.slug(), current.name(), current.price(), current.currency(), item.quantity()
        );
    }

    private static void requireSingleCurrency(List<OrderLineSnapshot> lines) {
        var currencies = new HashSet<String>();
        lines.forEach(line -> currencies.add(line.currency().toUpperCase()));
        if (currencies.size() != 1) {
            throw OrderingException.multipleCurrencies();
        }
    }

    private Order loadAny(UUID orderId) {
        return orders.findDetailedById(orderId)
                .orElseThrow(() -> OrderingException.orderNotFound(orderId));
    }

    private static OrderingException mapInventory(InventoryOperationException error) {
        return switch (error.getReason()) {
            case INSUFFICIENT_STOCK -> OrderingException.insufficientStock(error.getProductId(), error);
            case INVENTORY_NOT_FOUND, PRODUCT_UNAVAILABLE -> OrderingException.stockUnavailable(error.getProductId(), error);
            case CONCURRENT_UPDATE -> OrderingException.concurrentModification(error);
            case INVALID_STATE, INVALID_QUANTITY, STOCK_ALREADY_INITIALIZED, EDITION_LIMIT_EXCEEDED ->
                    OrderingException.inventoryState(error.getProductId(), error.getMessage(), error);
        };
    }

    private OrderingModels.OrderView toView(Order order) {
        var items = order.getItems().stream()
                .map(item -> new OrderingModels.ItemView(
                        item.getProductId(),
                        item.getProductSlug(),
                        item.getProductName(),
                        item.getUnitPrice(),
                        item.getCurrency(),
                        item.getQuantity(),
                        item.lineTotal()
                ))
                .toList();
        return new OrderingModels.OrderView(
                order.getId(),
                order.getSourceCartId(),
                order.getStatus().name(),
                order.getCurrency(),
                order.getSubtotal(),
                order.getVersion(),
                items,
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getConfirmedAt(),
                order.getCancelledAt()
        );
    }
}
