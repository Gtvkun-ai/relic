package com.relic.catalog.drop;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DropController {

    private final DropRepository drops;

    public DropController(DropRepository drops) {
        this.drops = drops;
    }

    public record DropView(UUID id, String slug, String name, String description,
                           UUID productId, int editionSize, int perAccountLimit,
                           Instant opensAt, Instant closesAt, String status) {
        public static DropView from(DropItem d) {
            return new DropView(d.getId(), d.getSlug(), d.getName(), d.getDescription(),
                    d.getProductId(), d.getEditionSize(), d.getPerAccountLimit(),
                    d.getOpensAt(), d.getClosesAt(), d.getStatus());
        }
    }

    public record CreateDropRequest(
            @NotBlank String slug,
            @NotBlank String name,
            String description,
            @NotNull UUID productId,
            @NotNull @Min(1) Integer editionSize,
            @NotNull @Min(1) Integer perAccountLimit,
            @NotNull Instant opensAt,
            @NotNull Instant closesAt
    ) {}

    @GetMapping("/drops")
    @Transactional(readOnly = true)
    public List<DropView> listDrops() {
        return drops.findAll().stream().map(DropView::from).toList();
    }

    @GetMapping("/drops/{slug}")
    @Transactional(readOnly = true)
    public DropView getDrop(@PathVariable String slug) {
        return drops.findBySlug(slug).map(DropView::from)
                .orElseThrow(() -> new IllegalArgumentException("Drop not found: " + slug));
    }

    @PostMapping("/admin/drops")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    @Transactional
    public DropView createDrop(@Valid @RequestBody CreateDropRequest req) {
        if (drops.findBySlug(req.slug()).isPresent()) {
            throw new IllegalArgumentException("Drop slug already exists: " + req.slug());
        }
        var drop = DropItem.create(req.slug(), req.name(), req.description(),
                req.productId(), req.editionSize(), req.perAccountLimit(),
                req.opensAt(), req.closesAt());
        return DropView.from(drops.save(drop));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public java.util.Map<String, String> handleBadRequest(IllegalArgumentException ex) {
        return java.util.Map.of("code", "DROP_INVALID", "message", ex.getMessage());
    }
}

