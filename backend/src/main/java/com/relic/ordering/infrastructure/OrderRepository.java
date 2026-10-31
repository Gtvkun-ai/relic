package com.relic.ordering.infrastructure;

import com.relic.ordering.domain.Order;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @EntityGraph(attributePaths = "items")
    List<Order> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    @EntityGraph(attributePaths = "items")
    List<Order> findAllByOrderByCreatedAtDesc();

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
