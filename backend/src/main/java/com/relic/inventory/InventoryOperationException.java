package com.relic.inventory;

import java.util.UUID;

/**
 * Exception công khai của Inventory.
 *
 * <p>Dùng reason thay vì bắt module gọi phải biết các exception implementation nội bộ.
 * Sau này HTTP adapter có thể map reason sang 404/409/422 mà không làm bẩn domain.</p>
 */
public class InventoryOperationException extends RuntimeException {

    public enum Reason {
        PRODUCT_UNAVAILABLE,
        STOCK_ALREADY_INITIALIZED,
        EDITION_LIMIT_EXCEEDED,
        INVENTORY_NOT_FOUND,
        INVALID_QUANTITY,
        INSUFFICIENT_STOCK,
        INVALID_STATE,
        CONCURRENT_UPDATE
    }

    private final Reason reason;
    private final UUID productId;

    private InventoryOperationException(Reason reason, UUID productId, String message) {
        super(message);
        this.reason = reason;
        this.productId = productId;
    }

    private InventoryOperationException(Reason reason, UUID productId, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.productId = productId;
    }

    public static InventoryOperationException productUnavailable(UUID productId) {
        return new InventoryOperationException(
                Reason.PRODUCT_UNAVAILABLE,
                productId,
                "Catalog product is missing or not active: " + productId
        );
    }

    public static InventoryOperationException alreadyInitialized(UUID productId) {
        return new InventoryOperationException(
                Reason.STOCK_ALREADY_INITIALIZED,
                productId,
                "Inventory was already initialized for product: " + productId
        );
    }

    public static InventoryOperationException editionLimitExceeded(UUID productId, int requested, int editionSize) {
        return new InventoryOperationException(
                Reason.EDITION_LIMIT_EXCEEDED,
                productId,
                "Initial stock " + requested + " exceeds edition size " + editionSize + " for product: " + productId
        );
    }

    public static InventoryOperationException restockEditionLimitExceeded(UUID productId, int resultingOnHand, int editionSize) {
        return new InventoryOperationException(
                Reason.EDITION_LIMIT_EXCEEDED,
                productId,
                "Restocked stock " + resultingOnHand + " exceeds edition size " + editionSize + " for product: " + productId
        );
    }

    public static InventoryOperationException notFound(UUID productId) {
        return new InventoryOperationException(
                Reason.INVENTORY_NOT_FOUND,
                productId,
                "Inventory does not exist for product: " + productId
        );
    }

    public static InventoryOperationException invalidInitialStock(UUID productId, int quantity) {
        return new InventoryOperationException(
                Reason.INVALID_QUANTITY,
                productId,
                "Initial stock must be zero or positive, received: " + quantity
        );
    }

    public static InventoryOperationException invalidQuantity(UUID productId, int quantity) {
        return new InventoryOperationException(
                Reason.INVALID_QUANTITY,
                productId,
                "Quantity must be greater than zero, received: " + quantity
        );
    }

    public static InventoryOperationException insufficientStock(UUID productId, int requested, int available) {
        return new InventoryOperationException(
                Reason.INSUFFICIENT_STOCK,
                productId,
                "Requested " + requested + " item(s) but only " + available + " available for product: " + productId
        );
    }

    public static InventoryOperationException invalidState(UUID productId, String message) {
        return new InventoryOperationException(Reason.INVALID_STATE, productId, message);
    }

    public static InventoryOperationException concurrentUpdate(UUID productId, Throwable cause) {
        return new InventoryOperationException(
                Reason.CONCURRENT_UPDATE,
                productId,
                "Inventory changed concurrently; reload stock before retrying product: " + productId,
                cause
        );
    }

    public Reason getReason() {
        return reason;
    }

    public UUID getProductId() {
        return productId;
    }
}
