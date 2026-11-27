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

    private final com.relic.catalog.infrastructure.ProductRepository products;

    public DropController(DropRepository drops, com.relic.catalog.infrastructure.ProductRepository products) {
        this.drops = drops;
        this.products = products;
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
            @NotBlank @jakarta.validation.constraints.Size(max=140) String slug,
            @NotBlank @jakarta.validation.constraints.Size(max=220) String name,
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
        // Tạo Drop và checkout dùng chung khóa Product, tránh thay đổi chính sách giữa transaction.
        var product = products.findLockedById(req.productId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm"));
        if (product.getStatus() != com.relic.catalog.domain.ProductStatus.ACTIVE || !product.isLimitedEdition() || !req.editionSize().equals(product.getEditionSize()))
            throw new IllegalArgumentException("Edition size của Drop phải bằng edition size của sản phẩm giới hạn");
        if (drops.findByProductId(req.productId()).isPresent())
            throw new IllegalArgumentException("Sản phẩm đã có Drop");
        var drop = DropItem.create(req.slug(), req.name(), req.description(),
                req.productId(), req.editionSize(), req.perAccountLimit(),
                req.opensAt(), req.closesAt());
        return DropView.from(drops.saveAndFlush(drop));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public java.util.Map<String, String> handleConflict() {
        return java.util.Map.of("code", "DROP_CONFLICT", "message", "Drop bị trùng hoặc vi phạm ràng buộc dữ liệu");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public java.util.Map<String, String> handleBadRequest(IllegalArgumentException ex) {
        return java.util.Map.of("code", "DROP_INVALID", "message", ex.getMessage());
    }
}

