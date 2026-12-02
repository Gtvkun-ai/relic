package com.relic.inventory;

import com.relic.catalog.CatalogProducts;
import com.relic.inventory.domain.InventoryItem;
import com.relic.inventory.infrastructure.InventoryItemRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import static com.relic.inventory.InventoryOperationException.Reason.CONCURRENT_UPDATE;
import static com.relic.inventory.InventoryOperationException.Reason.EDITION_LIMIT_EXCEEDED;
import static com.relic.inventory.InventoryOperationException.Reason.INSUFFICIENT_STOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * V2 inventory integration suite.
 *
 * <p>PostgreSQL thật là phần quan trọng: optimistic locking chỉ có ý nghĩa khi hai transaction
 * thực sự tranh chấp trên cùng một row, không phải khi mock repository.</p>
 */
@ApplicationModuleTest
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class InventoryPostgresIntegrationTest {

    @Autowired
    private InventoryOperations inventory;

    @Autowired
    private InventoryItemRepository inventoryRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private CatalogProducts catalogProducts;

    @BeforeEach
    void cleanInventory() {
        inventoryRepository.deleteAllInBatch();
        reset(catalogProducts);
    }

    @Test
    void limitedEditionCannotInitializeMoreStockThanEditionSize() {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 5);

        assertThatThrownBy(() -> inventory.initializeStock(productId, 6))
                .isInstanceOfSatisfying(InventoryOperationException.class, exception ->
                        assertThat(exception.getReason()).isEqualTo(EDITION_LIMIT_EXCEEDED));

        assertThat(inventoryRepository.findByProductId(productId)).isEmpty();
    }

    @Test
    void reserveReleaseAndCommitKeepInventoryInvariant() {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 3);

        var initial = inventory.initializeStock(productId, 3);
        var reserved = inventory.reserve(productId, 2);
        var released = inventory.release(productId, 1);
        var committed = inventory.commit(productId, 1);

        assertThat(initial.available()).isEqualTo(3);
        assertThat(reserved.reserved()).isEqualTo(2);
        assertThat(reserved.available()).isEqualTo(1);
        assertThat(released.reserved()).isEqualTo(1);

        // Sau commit: một món rời kho, reservation tương ứng cũng được xóa.
        assertThat(committed.onHand()).isEqualTo(2);
        assertThat(committed.reserved()).isZero();
        assertThat(committed.available()).isEqualTo(2);
        assertThat(committed.version()).isGreaterThan(initial.version());
    }

    @Test
    void publicServiceNeverOversellsWhenTwoBuyersRaceForLastUnit() throws Exception {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 1);
        inventory.initializeStock(productId, 1);

        var start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Object> buyer = () -> {
                await(start);
                try {
                    return inventory.reserve(productId, 1);
                } catch (InventoryOperationException rejected) {
                    return rejected;
                }
            };

            var first = executor.submit(buyer);
            var second = executor.submit(buyer);
            var outcomes = java.util.List.of(first.get(), second.get());

            var successes = outcomes.stream().filter(InventorySnapshot.class::isInstance).toList();
            var rejections = outcomes.stream().filter(InventoryOperationException.class::isInstance).toList();

            assertThat(successes).hasSize(1);
            assertThat(rejections).singleElement().satisfies(outcome -> {
                var rejected = (InventoryOperationException) outcome;
                assertThat(rejected.getReason()).isIn(INSUFFICIENT_STOCK, CONCURRENT_UPDATE);
            });
        }

        var finalStock = inventory.getStock(productId);
        assertThat(finalStock.onHand()).isEqualTo(1);
        assertThat(finalStock.reserved()).isEqualTo(1);
        assertThat(finalStock.available()).isZero();

        assertThatThrownBy(() -> inventory.reserve(productId, 1))
                .isInstanceOfSatisfying(InventoryOperationException.class, exception ->
                        assertThat(exception.getReason()).isEqualTo(INSUFFICIENT_STOCK));
    }

    @Test
    void staleVersionIsRejectedByRealPostgresInsteadOfLostUpdate() throws Exception {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 1);
        inventory.initializeStock(productId, 1);

        // Barrier nằm SAU SELECT: ép cả hai transaction cùng giữ entity version=0 trước khi UPDATE.
        // Nhờ vậy test deterministic hơn việc chỉ "bắn hai thread thật nhanh".
        var afterRead = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Throwable> transaction = () -> {
                try {
                    transactionTemplate.executeWithoutResult(status -> {
                        var item = inventoryRepository.findByProductId(productId).orElseThrow();
                        await(afterRead);
                        item.reserve(1);
                        inventoryRepository.saveAndFlush(item);
                    });
                    return null;
                } catch (Throwable failure) {
                    return failure;
                }
            };

            var first = executor.submit(transaction);
            var second = executor.submit(transaction);
            // Arrays.asList cho phép một phần tử null (transaction thắng trả null).
            var failures = java.util.Arrays.asList(first.get(), second.get());
            var successfulTransactions = failures.stream().filter(java.util.Objects::isNull).toList();
            var failedTransactions = failures.stream().filter(java.util.Objects::nonNull).toList();

            assertThat(successfulTransactions).hasSize(1);
            assertThat(failedTransactions).singleElement()
                    .satisfies(failure -> assertThat(causeChainContains(
                            failure,
                            OptimisticLockingFailureException.class
                    )).isTrue());
        }

        var stored = inventoryRepository.findByProductId(productId).orElseThrow();
        assertThat(stored.getReserved()).isEqualTo(1);
        assertThat(stored.available()).isZero();
        assertThat(stored.getVersion()).isEqualTo(1L);
    }

    @Test
    void restockIncreasesOnHandAndAvailableKeepingReservedAndOptimisticLockVersion() {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 10);

        var initial = inventory.initializeStock(productId, 5);
        var reserved = inventory.reserve(productId, 2);
        var restocked = inventory.restock(productId, 4);

        assertThat(restocked.onHand()).isEqualTo(9);
        assertThat(restocked.reserved()).isEqualTo(2);
        assertThat(restocked.available()).isEqualTo(7);
        assertThat(restocked.version()).isGreaterThan(reserved.version());
        assertThat(initial.version()).isLessThan(restocked.version());
    }

    @Test
    void restockEnforcesEditionLimitAndPositiveQuantity() {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 10);
        inventory.initializeStock(productId, 8);

        assertThatThrownBy(() -> inventory.restock(productId, 3))
                .isInstanceOfSatisfying(InventoryOperationException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(EDITION_LIMIT_EXCEEDED));

        assertThatThrownBy(() -> inventory.restock(productId, 0))
                .isInstanceOfSatisfying(InventoryOperationException.class, ex ->
                        assertThat(ex.getReason()).isEqualTo(InventoryOperationException.Reason.INVALID_QUANTITY));

        assertThat(inventory.getStock(productId).onHand()).isEqualTo(8);
    }

    @Test
    void restockRejectsStaleVersionUnderConcurrentUpdate() throws Exception {
        var productId = UUID.randomUUID();
        activeLimitedProduct(productId, 20);
        inventory.initializeStock(productId, 5);

        var afterRead = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Throwable> tx = () -> {
                try {
                    transactionTemplate.executeWithoutResult(status -> {
                        var item = inventoryRepository.findByProductId(productId).orElseThrow();
                        await(afterRead);
                        item.restock(3);
                        inventoryRepository.saveAndFlush(item);
                    });
                    return null;
                } catch (Throwable failure) {
                    return failure;
                }
            };
            var first = executor.submit(tx);
            var second = executor.submit(tx);
            var results = java.util.Arrays.asList(first.get(), second.get());
            assertThat(results.stream().filter(java.util.Objects::isNull).toList()).hasSize(1);
            assertThat(results.stream().filter(java.util.Objects::nonNull).toList()).singleElement()
                    .satisfies(f -> assertThat(causeChainContains(f, OptimisticLockingFailureException.class)).isTrue());
        }

        var stored = inventory.getStock(productId);
        assertThat(stored.onHand()).isEqualTo(8);
        assertThat(stored.version()).isEqualTo(1L);
    }

    private void activeLimitedProduct(UUID productId, int editionSize) {
        when(catalogProducts.findActiveProduct(productId)).thenReturn(Optional.of(
                new CatalogProducts.ProductReference(productId, true, editionSize)
        ));
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await();
        } catch (Exception interruptedOrBroken) {
            throw new IllegalStateException("Concurrency test barrier failed", interruptedOrBroken);
        }
    }

    private static boolean causeChainContains(Throwable failure, Class<? extends Throwable> expectedType) {
        for (var cursor = failure; cursor != null; cursor = cursor.getCause()) {
            if (expectedType.isInstance(cursor)) {
                return true;
            }
        }
        return false;
    }
}
