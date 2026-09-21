package com.relic.ordering.infrastructure;

import com.relic.ordering.domain.Order;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @EntityGraph(attributePaths = "items")
    List<Order> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    @EntityGraph(attributePaths = "items")
    @Query("select o from RelicOrder o where o.id = :id and o.ownerId = :ownerId")
    Optional<Order> findDetailedByIdAndOwnerId(@Param("id") UUID id, @Param("ownerId") UUID ownerId);

    @EntityGraph(attributePaths = "items")
    @Query("select o from RelicOrder o where o.id = :id")
    Optional<Order> findDetailedById(@Param("id") UUID id);
}
