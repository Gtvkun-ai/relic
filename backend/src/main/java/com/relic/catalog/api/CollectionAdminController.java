package com.relic.catalog.api;

import com.relic.catalog.application.CatalogAdminService;
import com.relic.catalog.application.CatalogAdminService.CollectionAdminView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** API quản lý bộ sưu tập / loại hàng (controller mỏng ủy quyền cho CatalogAdminService). */
@RestController
@RequestMapping("/api/v1/admin/collections")
@PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
public class CollectionAdminController {

    private final CatalogAdminService adminService;

    public CollectionAdminController(CatalogAdminService adminService) {
        this.adminService = adminService;
    }

    public record CreateCollection(
            @NotBlank @Size(max = 120) String slug,
            @NotBlank @Size(max = 180) String name,
            @Size(max = 800) String description
    ) {}

    public record UpdateCollection(
            @NotBlank @Size(max = 180) String name,
            @Size(max = 800) String description,
            Boolean active
    ) {}

    @GetMapping
    public List<CollectionAdminView> list() {
        return adminService.listCollections();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CollectionAdminView create(@Valid @RequestBody CreateCollection body) {
        return adminService.createCollection(body.slug(), body.name(), body.description());
    }

    @PutMapping("/{id}")
    public CollectionAdminView update(@PathVariable UUID id, @Valid @RequestBody UpdateCollection body) {
        return adminService.updateCollection(id, body.name(), body.description(), body.active());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(IllegalArgumentException error) {
        return Map.of("code", "COLLECTION_INVALID", "message", error.getMessage());
    }
}
