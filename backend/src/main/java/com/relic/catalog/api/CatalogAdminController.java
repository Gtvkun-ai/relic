package com.relic.catalog.api;

import com.relic.catalog.application.CatalogAdminService;
import com.relic.catalog.application.CatalogAdminService.AttributeInput;
import com.relic.catalog.application.CatalogAdminService.ProductAdminView;
import com.relic.catalog.application.CatalogAdminService.ProductAttributeView;
import com.relic.catalog.application.CatalogAdminService.ProductImageView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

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

    public record AttributePayload(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Size(max = 500) String value,
            @Min(0) Integer sortOrder
    ) {
        AttributeInput toInput() {
            return new AttributeInput(key, value, sortOrder);
        }
    }

    public record CreateProduct(
            @NotBlank @Size(max = 140) String slug,
            @NotBlank @Size(max = 220) String name,
            @NotBlank @Size(max = 1600) String description,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            @NotBlank String collectionSlug,
            @NotNull @Min(1) Integer editionSize,
            @Valid List<AttributePayload> attributes,
            @Size(max = 4000) String story
    ) {}

    public record UpdateProduct(
            @NotBlank @Size(max = 220) String name,
            @NotBlank @Size(max = 1600) String description,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            @Size(max = 120) String collectionSlug,
            @Min(1) Integer editionSize,
            @Valid List<AttributePayload> attributes,
            @Size(max = 4000) String story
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
                body.price(), body.collectionSlug(), body.editionSize(),
                toInputs(body.attributes()), body.story()
        );
    }

    @PutMapping("/{id}")
    public ProductAdminView update(@PathVariable UUID id, @Valid @RequestBody UpdateProduct body) {
        return adminService.update(
                id, body.name(), body.description(), body.price(),
                body.collectionSlug(), body.editionSize(),
                toInputs(body.attributes()), body.story()
        );
    }

    @DeleteMapping("/{id}")
    public ProductAdminView archive(@PathVariable UUID id) {
        return adminService.archive(id);
    }

    @PostMapping("/{id}/activate")
    public ProductAdminView activate(@PathVariable UUID id) {
        return adminService.activate(id);
    }

    /* ---------- Product Images (multipart upload + gallery) ---------- */

    @GetMapping("/{id}/images")
    public List<ProductImageView> listImages(@PathVariable UUID id) {
        return adminService.listImages(id);
    }

    @PostMapping(value = "/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ProductImageView uploadImage(
            @PathVariable UUID id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean primary
    ) {
        return adminService.uploadImage(id, file, primary);
    }

    @PutMapping("/{id}/images/{imageId}/primary")
    public ProductImageView setPrimaryImage(@PathVariable UUID id, @PathVariable UUID imageId) {
        return adminService.setPrimaryImage(id, imageId);
    }

    @DeleteMapping("/{id}/images/{imageId}")
    public List<ProductImageView> deleteImage(@PathVariable UUID id, @PathVariable UUID imageId) {
        return adminService.deleteImage(id, imageId);
    }

    /* ---------- Product Dynamic Attributes (specifications) ---------- */

    @GetMapping("/{id}/attributes")
    public List<ProductAttributeView> listAttributes(@PathVariable UUID id) {
        return adminService.listAttributes(id);
    }

    @PostMapping("/{id}/attributes")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductAttributeView addAttribute(
            @PathVariable UUID id,
            @Valid @RequestBody AttributePayload body
    ) {
        return adminService.addAttribute(id, body.key(), body.value(), body.sortOrder());
    }

    @PutMapping("/{id}/attributes/{attributeId}")
    public ProductAttributeView updateAttribute(
            @PathVariable UUID id,
            @PathVariable UUID attributeId,
            @Valid @RequestBody AttributePayload body
    ) {
        return adminService.updateAttribute(id, attributeId, body.key(), body.value(), body.sortOrder());
    }

    @DeleteMapping("/{id}/attributes/{attributeId}")
    public List<ProductAttributeView> deleteAttribute(@PathVariable UUID id, @PathVariable UUID attributeId) {
        return adminService.deleteAttribute(id, attributeId);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalid(IllegalArgumentException error) {
        return Map.of("code", "CATALOG_INVALID", "message", error.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> uploadTooLarge(MaxUploadSizeExceededException error) {
        return Map.of("code", "CATALOG_UPLOAD_TOO_LARGE", "message", "Kích thước file vượt quá giới hạn cho phép (tối đa 5MB)");
    }

    private static List<AttributeInput> toInputs(List<AttributePayload> payloads) {
        if (payloads == null) return null;
        return payloads.stream().map(AttributePayload::toInput).toList();
    }
}
