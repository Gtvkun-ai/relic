package com.relic.inventory.api;

import com.relic.inventory.InventorySnapshot;
import com.relic.inventory.infrastructure.InventoryItemRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

@RestController
@RequestMapping("/api/v1/inventory")
class InventoryBatchController {
    private final InventoryItemRepository items;
    InventoryBatchController(InventoryItemRepository items) { this.items = items; }
    // Một query cho tối đa 50 sản phẩm, không cache số lượng khả dụng.
    @GetMapping("/batch")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    ResponseEntity<List<InventorySnapshot>> batch(@RequestParam List<UUID> ids) {
        if (ids.isEmpty() || ids.size() > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "1-50 product IDs required");
        var rows = items.findByProductIdIn(new HashSet<>(ids)).stream().map(i -> new InventorySnapshot(
                i.getProductId(), i.getOnHand(), i.getReserved(), i.available(), i.getVersion())).toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rows);
    }
}
