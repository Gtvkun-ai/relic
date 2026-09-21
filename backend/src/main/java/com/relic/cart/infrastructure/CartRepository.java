package com.relic.cart.infrastructure;

import com.relic.cart.domain.Cart;
import com.relic.cart.domain.CartStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CartRepository extends JpaRepository<Cart, UUID> {

    /** Fetch items cùng cart để mapping response không phụ thuộc OpenEntityManagerInView. */
    @EntityGraph(attributePaths = "items")
    Optional<Cart> findByOwnerIdAndStatus(UUID ownerId, CartStatus status);

    @EntityGraph(attributePaths = "items")
    Optional<Cart> findByIdAndOwnerIdAndStatus(UUID id, UUID ownerId, CartStatus status);
}
