package com.relic.ordering.application;

import com.relic.cart.CartOperationException;
import com.relic.cart.CartOperations;
import com.relic.catalog.CatalogProducts;
import com.relic.catalog.LimitedEditions;
import com.relic.identity.IdentityContext;
import com.relic.identity.IdentityEmailDirectory;
import com.relic.inventory.InventoryOperationException;
import com.relic.inventory.InventoryOperations;
import com.relic.ordering.domain.Order;
import com.relic.ordering.OrderPayments;
import com.relic.ordering.OrderPaymentException;
import com.relic.ordering.domain.OrderLineSnapshot;
import com.relic.ordering.domain.OrderStatus;
import com.relic.ordering.events.OrderCancelled;
import com.relic.ordering.events.OrderConfirmed;
import com.relic.ordering.events.OrderPlaced;
import com.relic.ordering.infrastructure.OrderRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Application service/orchestrator cho Ordering.
 *
 * <h2>Ranh giới transaction cốt lõi</h2>
 * <p>RELIC vẫn giữ các invariant bắt buộc phải nhất quán ngay lập tức trong transaction đồng bộ:</p>
 * <ul>
 *     <li>checkout phải reserve Inventory trước khi Order được coi là hợp lệ;</li>
 *     <li>confirm phải commit reservation của Inventory;</li>
 *     <li>cancel phải release reservation;</li>
 *     <li>Cart/Order/Inventory lỗi ở bất kỳ bước nào thì toàn transaction rollback.</li>
 * </ul>
 *
 * <h2>V6 tách phần nào bằng event?</h2>
 * <p>Chỉ các side-effect thứ cấp, không quyết định tính đúng của giao dịch, mới đi qua domain event.
 * Ví dụ Notification cần biết OrderPlaced nhưng Notification lỗi KHÔNG được phép làm checkout rollback.</p>
 *
 * <p>Điểm rất quan trọng: {@link ApplicationEventPublisher#publishEvent(Object)} được gọi KHI transaction gốc
 * vẫn đang mở. Spring Modulith Event Publication Registry vì thế có thể ghi publication vào chính transaction đó.
 * Nếu transaction gốc rollback thì cả Order lẫn publication đều biến mất. Nếu commit thành công thì publication
 * tồn tại bền để listener bất đồng bộ xử lý sau commit.</p>
 */
@Service
public class OrderingService implements OrderPayments {

    private final OrderRepository orders;
    private final CartOperations carts;
    private final CatalogProducts catalogProducts;
    private final InventoryOperations inventory;
    private final LimitedEditions limitedEditions;
    private final IdentityContext identityContext;
    private final IdentityEmailDirectory emailDirectory;
    private final ApplicationEventPublisher domainEvents;

    public OrderingService(
            OrderRepository orders,
            CartOperations carts,
            CatalogProducts catalogProducts,
            InventoryOperations inventory,
            LimitedEditions limitedEditions,
            IdentityContext identityContext,
            IdentityEmailDirectory emailDirectory,
            ApplicationEventPublisher domainEvents
    ) {
        this.orders = orders;
        this.carts = carts;
        this.catalogProducts = catalogProducts;
        this.inventory = inventory;
        this.limitedEditions = limitedEditions;
        this.identityContext = identityContext;
        this.emailDirectory = emailDirectory;
        this.domainEvents = domainEvents;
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

        // Cart snapshot phục vụ UX. Ngay trước checkout phải hỏi lại Catalog để chống charge giá cũ.
        // Khóa theo UUID trước khi kiểm tra chính sách/giá, tránh hai checkout cùng vượt quota.
        var policies = new java.util.HashMap<UUID, LimitedEditions.Policy>();
        cart.items().stream().map(CartOperations.Item::productId).distinct().sorted()
                .forEach(id -> policies.put(id, limitedEditions.lockPolicy(id).orElseThrow(() -> OrderingException.productUnavailable(id))));
        var lines = cart.items().stream()
                .map(this::revalidate)
                .sorted(java.util.Comparator.comparing(OrderLineSnapshot::productId))
                .toList();
        requireSingleCurrency(lines);
        var now = Instant.now();
        for (var line : lines) {
            var policy = policies.get(line.productId());
            if (!policy.canCheckout(now)) throw OrderingException.drop(OrderingException.Reason.DROP_CLOSED,
                    line.productId(), "Drop chưa mở bán hoặc đã kết thúc");
            if (policy.accountLimit() != null && orders.activeQuantityForOwner(line.productId(), actor.userId()) + line.quantity() > policy.accountLimit())
                throw OrderingException.drop(OrderingException.Reason.DROP_ACCOUNT_LIMIT, line.productId(), "Vượt giới hạn mua trên mỗi tài khoản");
            if (policy.editionSize() != null && orders.activeQuantity(line.productId()) + line.quantity() > policy.editionSize())
                throw OrderingException.drop(OrderingException.Reason.DROP_EDITION_LIMIT, line.productId(), "Đã vượt số lượng phiên bản giới hạn");
        }

        try {
            // CORE INVARIANT: reserve là đồng bộ và cùng transaction với Order.
            // Không chuyển đoạn này thành async event listener: nếu stock không reserve được thì checkout phải fail ngay.
            lines.forEach(line -> inventory.reserve(line.productId(), line.quantity()));

            var order = orders.saveAndFlush(Order.place(actor.userId(), cart.cartId(), lines));
            carts.markCheckedOut(actor.userId(), cart.cartId());

            /*
             * V6 - publish SAU khi các thay đổi cốt lõi đã thành công nhưng TRƯỚC khi transaction commit.
             *
             * Spring event dispatch thông thường là in-process, nhưng @ApplicationModuleListener là
             * transactional-after-commit + async. Spring Modulith registry sẽ nhận ra listener đó và persist một
             * publication record trong transaction hiện tại. Vì vậy không có "khoảng trống nguy hiểm" kiểu:
             *
             *     COMMIT order -> process chết -> chưa kịp enqueue notification -> event mất.
             *
             * eventId là idempotency key cấp business. Nếu publication được resubmit, consumer thấy cùng eventId.
             */
            domainEvents.publishEvent(new OrderPlaced(
                    UUID.randomUUID(),
                    order.getId(),
                    order.getOwnerId(),
                    order.getSourceCartId(),
                    order.getSubtotal(),
                    order.getCurrency(),
                    order.getItems().stream().mapToInt(item -> item.getQuantity()).sum(),
                    order.getCreatedAt() == null ? Instant.now() : order.getCreatedAt()
            ));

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
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public List<OrderingModels.OrderView> allOrders() {
        return orders.findAllByOrderByCreatedAtDesc().stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public OrderingModels.AdminOrderPage adminOrders(OrderStatus status, int requestedPage, int requestedSize) {
        var page = Math.max(requestedPage, 0);
        var size = Math.min(Math.max(requestedSize, 1), 100);
        var idPage = orders.findAdminOrderIds(status, PageRequest.of(page, size));
        var ids = idPage.getContent();
        if (ids.isEmpty()) {
            return new OrderingModels.AdminOrderPage(List.of(), idPage.getNumber(), idPage.getSize(),
                    idPage.getTotalElements(), idPage.getTotalPages());
        }
        Map<UUID, Order> byId = orders.findDetailedByIdIn(ids).stream()
                .collect(Collectors.toMap(Order::getId, Function.identity()));
        List<Order> ordered = ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
        var buyerIds = ordered.stream().map(Order::getOwnerId).collect(Collectors.toSet());
        Map<UUID, String> emails = emailDirectory.emailsOf(buyerIds);
        var items = ordered.stream()
                .map(order -> toAdminView(order, emails.get(order.getOwnerId())))
                .toList();
        return new OrderingModels.AdminOrderPage(
                items,
                idPage.getNumber(),
                idPage.getSize(),
                idPage.getTotalElements(),
                idPage.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public OrderingModels.AdminOrderView adminOrder(UUID orderId) {
        var order = orders.findDetailedById(orderId)
                .orElseThrow(() -> OrderingException.orderNotFound(orderId));
        var buyerEmail = emailDirectory.emailOf(order.getOwnerId()).orElse(null);
        return toAdminView(order, buyerEmail);
    }

    /** Job gọi với mỗi order một transaction; khóa row để không tranh chấp với payment start. */
    @Transactional
    public void expireUnstartedOrder(UUID orderId) {
        var optional = orders.findLockedByIdForExpiry(orderId);
        if (optional.isEmpty()) return;
        var order = optional.get();
        if (!order.isUnpaidReservationExpired(Instant.now())) return;
        order.cancel();
        order.getItems().stream().sorted(java.util.Comparator.comparing(com.relic.ordering.domain.OrderItem::getProductId)).forEach(item -> inventory.release(item.getProductId(), item.getQuantity()));
        orders.saveAndFlush(order);
        domainEvents.publishEvent(new OrderCancelled(UUID.randomUUID(), order.getId(),
                order.getOwnerId(), order.getCancelledAt()));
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
        var order = orders.findLockedById(orderId).orElseThrow(() -> OrderingException.orderNotFound(orderId));
        if (order.isOnlinePaymentStarted()) {
            throw OrderingException.invalidState(orderId, "Online payment can only be confirmed through verified VNPay IPN or reconciliation");
        }
        return confirmPendingOrder(orderId, order);
    }

    /**
     * Đồ án cho phép khách tự xác nhận đã chuyển khoản VietQR. Đây là thao tác demo,
     * không thay thế đối soát giao dịch ngân hàng và không dùng cho đơn đã gửi sang VNPay.
     */
    @Transactional
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderingModels.OrderView confirmVietQrPayment(UUID orderId) {
        var actor = identityContext.requireCurrentActor();
        var order = orders.findLockedById(orderId)
                .filter(candidate -> candidate.getOwnerId().equals(actor.userId()))
                .orElseThrow(() -> OrderingException.orderNotFound(orderId));
        if (!"VND".equalsIgnoreCase(order.getCurrency())) {
            throw OrderingException.invalidState(orderId, "VietQR chỉ hỗ trợ đơn hàng VND");
        }
        if (order.isOnlinePaymentStarted()) {
            throw OrderingException.invalidState(orderId, "Đơn hàng đã bắt đầu thanh toán VNPay");
        }
        return confirmPendingOrder(orderId, order);
    }

    private OrderingModels.OrderView confirmPendingOrder(UUID orderId, Order order) {
        if (order.isUnpaidReservationExpired(Instant.now())) {
            throw OrderingException.invalidState(orderId, "Reservation đã hết hạn; khách cần đặt lại đơn");
        }
        try {
            // CORE INVARIANT: transition CONFIRMED và trừ stock thật phải cùng transaction.
            confirmWithCertificates(order);
            var saved = orders.saveAndFlush(order);

            // Side-effect thứ cấp (notification, analytics, RabbitMQ V7...) nghe event này sau commit.
            domainEvents.publishEvent(new OrderConfirmed(
                    UUID.randomUUID(),
                    saved.getId(),
                    saved.getOwnerId(),
                    saved.getConfirmedAt() == null ? Instant.now() : saved.getConfirmedAt()
            ));

            return toView(saved);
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
        var order = orders.findLockedById(orderId).filter(o -> privileged || o.getOwnerId().equals(actor.userId()))
                .orElseThrow(() -> OrderingException.orderNotFound(orderId));

        if (order.isOnlinePaymentStarted()) {
            throw OrderingException.invalidState(orderId, "Online payment pending; cancellation requires provider reconciliation");
        }
        try {
            // CORE INVARIANT: cancel và release reservation phải thành công/rollback cùng nhau.
            order.cancel();
            order.getItems().stream().sorted(java.util.Comparator.comparing(com.relic.ordering.domain.OrderItem::getProductId)).forEach(item -> inventory.release(item.getProductId(), item.getQuantity()));
            var saved = orders.saveAndFlush(order);

            domainEvents.publishEvent(new OrderCancelled(
                    UUID.randomUUID(),
                    saved.getId(),
                    saved.getOwnerId(),
                    saved.getCancelledAt() == null ? Instant.now() : saved.getCancelledAt()
            ));

            return toView(saved);
        } catch (IllegalStateException invalidState) {
            throw OrderingException.invalidState(orderId, invalidState.getMessage());
        } catch (InventoryOperationException inventoryError) {
            throw mapInventory(inventoryError);
        } catch (OptimisticLockingFailureException concurrent) {
            throw OrderingException.concurrentModification(concurrent);
        }
    }

    @Override
    @Transactional
    public PayableOrder beginOnlinePayment(UUID orderId, UUID customerId) {
        var order = orders.findLockedById(orderId)
                .orElseThrow(() -> new OrderPaymentException(OrderPaymentException.Reason.ORDER_NOT_FOUND, orderId, "Order not found"));
        // Ownership validation at the service boundary, never trust an arbitrary orderId from frontend.
        if (!order.getOwnerId().equals(customerId)) {
            throw new OrderPaymentException(OrderPaymentException.Reason.ORDER_NOT_FOUND, orderId, "Order not found");
        }
        try {
            order.beginOnlinePayment();
            orders.saveAndFlush(order);
            return new PayableOrder(order.getId(), order.getOwnerId(), order.getSubtotal(), order.getCurrency());
        } catch (IllegalStateException e) {
            throw new OrderPaymentException(OrderPaymentException.Reason.INVALID_STATE, orderId, e.getMessage());
        }
    }

    @Override
    @Transactional
    public void settleOnlinePayment(UUID orderId, boolean succeeded) {
        var order = orders.findLockedById(orderId)
                .orElseThrow(() -> new OrderPaymentException(OrderPaymentException.Reason.ORDER_NOT_FOUND, orderId, "Order not found"));
        if (!order.isOnlinePaymentStarted()) {
            throw new OrderPaymentException(OrderPaymentException.Reason.INVALID_STATE, orderId, "Order was not initiated with online payment");
        }
        try {
            if (succeeded) {
                confirmWithCertificates(order);
                orders.saveAndFlush(order);
                domainEvents.publishEvent(new OrderConfirmed(UUID.randomUUID(), order.getId(),
                        order.getOwnerId(), order.getConfirmedAt()));
            } else {
                order.cancel();
                order.getItems().stream().sorted(java.util.Comparator.comparing(com.relic.ordering.domain.OrderItem::getProductId)).forEach(item -> inventory.release(item.getProductId(), item.getQuantity()));
                orders.saveAndFlush(order);
                domainEvents.publishEvent(new OrderCancelled(UUID.randomUUID(), order.getId(),
                        order.getOwnerId(), order.getCancelledAt()));
            }
        } catch (IllegalStateException invalidState) {
            throw new OrderPaymentException(OrderPaymentException.Reason.INVALID_STATE, orderId, invalidState.getMessage());
        }
    }

    /** Cấp chứng nhận cùng transaction xác nhận đơn; RabbitMQ chỉ xử lý side-effect sau commit. */
    private void confirmWithCertificates(Order order) {
        var items = order.getItems().stream().sorted(java.util.Comparator.comparing(com.relic.ordering.domain.OrderItem::getProductId)).toList();
        items.forEach(item -> limitedEditions.lockPolicy(item.getProductId()).orElseThrow(() -> new IllegalStateException("Sản phẩm không tồn tại")));
        order.confirm();
        items.forEach(item -> {
            inventory.commit(item.getProductId(), item.getQuantity());
            limitedEditions.issue(item.getProductId(), order.getId(), order.getOwnerId(), item.getQuantity());
        });
        // V15: cùng đường confirm cho Merchant và VNPay IPN. Listener chỉ ghi outbox trong DB,
        // không gọi Kafka; nếu giao dịch rollback thì sự kiện thống kê cũng không tồn tại.
        items.forEach(item -> domainEvents.publishEvent(new com.relic.ordering.events.ConfirmedProductUnits(
                order.getId(), item.getProductId(), item.getQuantity(), order.getConfirmedAt())));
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
        var items = toItemViews(order);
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

    private OrderingModels.AdminOrderView toAdminView(Order order, String buyerEmail) {
        return new OrderingModels.AdminOrderView(
                order.getId(),
                order.getSourceCartId(),
                order.getOwnerId(),
                buyerEmail,
                order.getStatus().name(),
                order.getCurrency(),
                order.getSubtotal(),
                order.getVersion(),
                order.isOnlinePaymentStarted(),
                order.getReservationExpiresAt(),
                toItemViews(order),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getConfirmedAt(),
                order.getCancelledAt()
        );
    }

    private List<OrderingModels.ItemView> toItemViews(Order order) {
        return order.getItems().stream()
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
    }
}
