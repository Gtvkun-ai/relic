package com.relic.catalog;

import java.util.UUID;

/**
 * SPI (Dependency Inversion) để các module khác (Inventory, Ordering) cung cấp số lượng ấn bản
 * đang dùng (onHand/reserved/sold) khi Catalog kiểm tra giới hạn editionSize lúc cập nhật sản phẩm.
 *
 * <p>Giữ đúng phụ thuộc một chiều của Spring Modulith: Inventory/Ordering -> Catalog, không vòng tròn.</p>
 */
public interface EditionUsageLookup {

    Usage usageOf(UUID productId);

    record Usage(int onHand, int reserved, int sold) {
        public static final Usage ZERO = new Usage(0, 0, 0);
    }
}
