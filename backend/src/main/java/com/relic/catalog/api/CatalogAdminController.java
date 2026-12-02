package com.relic.catalog.api;

import com.relic.catalog.application.CatalogAdminService;
import com.relic.catalog.application.CatalogAdminService.ProductAdminView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** API quản lý catalog (controller mỏng ủy quyền cho CatalogAdminService). */
@RestController
@RequestMapping("/api/v1/admin/products")
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
public class CatalogAdminController {

    private final CatalogAdminService adminService;

    public CatalogAdminController(CatalogAdminService adminService) {
        this.adminService = adminService;
    }

    public record CreateProduct(
            @NotBlank @Size(max = 140) String slug,
            @NotBlank @Size(max = 220) String name,
            @NotBlank @Size(max = 1600) String description,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            @NotBlank String collectionSlug,
            @NotNull @Min(1) Integer editionSize
    ) {}

    public record UpdateProduct(
            @NotBlank @Size(max = 220) String name,
            @NotBlank @Size(max = 1600) String description,
            @NotNull @DecimalMin("0.00") BigDecimal price
    ) {}

    @GetMapping
    public List<ProductAdminView> list() {
        return adminService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductAdminView create(@Valid @RequestBody CreateProduct body) {
        return adminService.create(
                body.slug(), body.name(), body.description(),
                body.price(), body.collectionSlug(), body.editionSize()
        );
    }

    @PutMapping("/{id}")
    public ProductAdminView update(@PathVariable UUID id, @Valid @RequestBody UpdateProduct body) {
        return adminService.update(id, body.name(), body.description(), body.price());
    }

    @DeleteMapping("/{id}")
    public ProductAdminView archive(@PathVariable UUID id) {
        return adminService.archive(id);
    }

    @PostMapping("/{id}/activate")
    public ProductAdminView activate(@PathVariable UUID id) {
        return adminService.activate(id);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(IllegalArgumentException error) {
        return Map.of("code", "CATALOG_INVALID", "message", error.getMessage());
    }
}
