package com.relic.inventory.api;

import com.relic.inventory.InventoryOperations;
import com.relic.inventory.InventoryOperationException;
import com.relic.inventory.InventorySnapshot;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class InventoryController {
    private final InventoryOperations inventory;
    public InventoryController(InventoryOperations inventory) { this.inventory = inventory; }

    @GetMapping("/inventory/{productId}")
    public InventorySnapshot stock(@PathVariable UUID productId) { return inventory.getStock(productId); }

    public record InitializeRequest(@Min(0) int onHand) {}

    @PostMapping("/admin/inventory/{productId}/initialize")
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public InventorySnapshot initialize(@PathVariable UUID productId, @RequestBody InitializeRequest body) {
        return inventory.initializeStock(productId, body.onHand());
    }

    @ExceptionHandler(InventoryOperationException.class)
    public ResponseEntity<Map<String, String>> handle(InventoryOperationException ex) {
        var status = ex.getReason() == InventoryOperationException.Reason.INVENTORY_NOT_FOUND ? HttpStatus.NOT_FOUND : HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(Map.of("code", ex.getReason().name(), "message", ex.getMessage()));
    }
}
