package com.relic.ordering.application;

import com.relic.catalog.EditionUsageLookup;
import com.relic.ordering.infrastructure.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Triển khai {@link EditionUsageLookup} từ phía Ordering để Catalog không giảm editionSize
 * xuống thấp hơn số lượng sản phẩm đã bán (đơn CONFIRMED).
 */
@Component
@Transactional(readOnly = true)
class OrderingEditionUsageLookup implements EditionUsageLookup {

    private final OrderRepository orderRepository;

    OrderingEditionUsageLookup(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    public Usage usageOf(UUID productId) {
        long sold = orderRepository.confirmedQuantity(productId);
        return new Usage(0, 0, (int) Math.min(sold, Integer.MAX_VALUE));
    }
}
