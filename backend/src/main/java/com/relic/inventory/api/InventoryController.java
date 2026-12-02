package com.relic.inventory.api;

import com.relic.inventory.InventoryOperationException;
import com.relic.inventory.InventoryOperations;
import com.relic.inventory.InventorySnapshot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class InventoryController {
    private final InventoryOperations inventory;

    public InventoryController(InventoryOperations inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/inventory/{productId}")
    public InventorySnapshot stock(@PathVariable UUID productId) {
        return inventory.getStock(productId);
    }

    public record InitializeRequest(@Min(0) int onHand) {}

    public record RestockRequest(@Min(1) int quantity) {}

    @PostMapping("/admin/inventory/{productId}/initialize")
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public InventorySnapshot initialize(@PathVariable UUID productId, @Valid @RequestBody InitializeRequest body) {
        return inventory.initializeStock(productId, body.onHand());
    }

    @PostMapping("/admin/inventory/{productId}/restock")
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public InventorySnapshot restock(@PathVariable UUID productId, @Valid @RequestBody RestockRequest body) {
        return inventory.restock(productId, body.quantity());
    }

    @ExceptionHandler(InventoryOperationException.class)
    public ResponseEntity<Map<String, String>> handle(InventoryOperationException ex) {
        var status = switch (ex.getReason()) {
            case INVENTORY_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case INVALID_QUANTITY -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).body(Map.of("code", ex.getReason().name(), "message", ex.getMessage()));
    }
}
