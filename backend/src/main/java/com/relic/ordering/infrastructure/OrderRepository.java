package com.relic.ordering.infrastructure;

import com.relic.ordering.domain.Order;
import com.relic.ordering.domain.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    // Đếm cả đơn đang giữ hàng và đơn đã xác nhận; đơn hủy không chiếm suất.
    @Query(value = "select coalesce(sum(i.quantity),0) from order_items i join orders o on o.id=i.order_id where i.product_id=:productId and o.status in ('PENDING_CONFIRMATION','CONFIRMED')", nativeQuery = true)
    long activeQuantity(@Param("productId") UUID productId);

    @Query(value = "select coalesce(sum(i.quantity),0) from order_items i join orders o on o.id=i.order_id where i.product_id=:productId and o.status = 'CONFIRMED'", nativeQuery = true)
    long confirmedQuantity(@Param("productId") UUID productId);

    @Query(value = "select coalesce(sum(i.quantity),0) from order_items i join orders o on o.id=i.order_id where i.product_id=:productId and o.owner_id=:ownerId and o.status in ('PENDING_CONFIRMATION','CONFIRMED')", nativeQuery = true)
    long activeQuantityForOwner(@Param("productId") UUID productId, @Param("ownerId") UUID ownerId);

    @EntityGraph(attributePaths = "items")
    List<Order> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    @EntityGraph(attributePaths = "items")
    List<Order> findAllByOrderByCreatedAtDesc();

    // Phân trang 2 bước (ID trước, EntityGraph sau) để tránh Hibernate fetch-join phân trang trên RAM.
    @Query(value = "select o.id from RelicOrder o where (:status is null or o.status = :status) order by o.createdAt desc",
            countQuery = "select count(o) from RelicOrder o where (:status is null or o.status = :status)")
    Page<UUID> findAdminOrderIds(@Param("status") OrderStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "items")
    @Query("select o from RelicOrder o where o.id in :ids order by o.createdAt desc")
    List<Order> findDetailedByIdIn(@Param("ids") Collection<UUID> ids);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from RelicOrder o where o.id = :id")
    Optional<Order> findLockedByIdForExpiry(@Param("id") UUID id);

    @Query(value = "select id from orders where status = 'PENDING_CONFIRMATION' and online_payment_started = false and reservation_expires_at <= now() order by reservation_expires_at limit 100", nativeQuery = true)
    List<UUID> findExpiredUnpaidIds();

    @EntityGraph(attributePaths = "items")
    @Query("select o from RelicOrder o where o.id = :id and o.ownerId = :ownerId")
    Optional<Order> findDetailedByIdAndOwnerId(@Param("id") UUID id, @Param("ownerId") UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from RelicOrder o where o.id = :id")
    Optional<Order> findLockedById(@Param("id") UUID id);

    @EntityGraph(attributePaths = "items")
    @Query("select o from RelicOrder o where o.id = :id")
    Optional<Order> findDetailedById(@Param("id") UUID id);
}
