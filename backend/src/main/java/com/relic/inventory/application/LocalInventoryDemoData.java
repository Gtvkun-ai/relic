package com.relic.inventory.application;

import com.relic.catalog.CatalogProducts;
import com.relic.inventory.InventoryOperations;
import com.relic.inventory.InventoryOperationException;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Tạo tồn kho bản demo một lần sau khi Catalog seed; không tác động môi trường production. */
@Component
@Profile("local")
public class LocalInventoryDemoData {
    private final CatalogProducts catalog;
    private final InventoryOperations inventory;
    public LocalInventoryDemoData(CatalogProducts catalog, InventoryOperations inventory) {
        this.catalog = catalog; this.inventory = inventory;
    }
    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        var demoSlugs = java.util.Set.of("moon-phase-field-notes", "obsidian-relay-model",
                "signal-fragment-03", "field-recorder-miniature",
                "mondo-adventure-time-marceline-bubblegum", "mondo-tmnt-michelangelo-timed-edition",
                "mondo-gargoyles-goliath-limited-edition", "mondo-galactus-comic-deco",
                "goofy-powerline-max-figure-set", "xmen-beast-figure-limited",
                "superman-animated-series-figure", "over-garden-wall-chapter-2-set",
                "harley-quinn-poison-ivy-figure-set", "batman-two-face-figure-limited",
                "doctor-doom-soft-vinyl-comic-deco", "ultraman-jirahs-soft-vinyl",
                "ultraman-soft-vinyl-1966", "godzilla-hedorah-soft-vinyl-set",
                "adventure-time-poster-timed-edition", "street-fighter-poster",
                "ultraman-vs-jirahs-poster", "godzilla-minus-one-poster");
        for (var product : catalog.listActiveEditions()) {
            var slug = catalog.findSellableProduct(product.id()).map(com.relic.catalog.CatalogProducts.SellableProduct::slug).orElse("");
            if (!demoSlugs.contains(slug)) continue;
            if (product.editionSize() == null) continue;
            try { inventory.getStock(product.id()); }
            catch (InventoryOperationException missing) {
                if (missing.getReason() != InventoryOperationException.Reason.INVENTORY_NOT_FOUND) throw missing;
                inventory.initializeStock(product.id(), product.editionSize());
            }
        }
    }
}
