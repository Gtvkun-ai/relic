package com.relic.catalog.api;

import com.relic.catalog.application.CatalogModels.CatalogPage;
import com.relic.catalog.application.CatalogModels.CollectionSummary;
import com.relic.catalog.application.CatalogModels.ProductSummary;
import com.relic.catalog.application.CatalogQuery;
import com.relic.catalog.application.CatalogQueryService;
import com.relic.catalog.application.CatalogSort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final CatalogQueryService catalogQueryService;

    public CatalogController(CatalogQueryService catalogQueryService) {
        this.catalogQueryService = catalogQueryService;
    }

    @GetMapping("/products")
    public CatalogPage listProducts(
            @RequestParam(required = false, name = "q") String query,
            @RequestParam(required = false) String collection,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(defaultValue = "NEWEST") CatalogSort sort
    ) {
        // Controller chỉ chuyển HTTP input thành use-case input; query logic nằm ở application layer.
        return catalogQueryService.search(new CatalogQuery(
                query, collection, minPrice, maxPrice, page, size, sort
        ));
    }

    @GetMapping("/products/{slug}")
    public ProductSummary getProduct(@PathVariable String slug) {
        return catalogQueryService.findBySlug(slug);
    }

    @GetMapping("/collections")
    public List<CollectionSummary> listCollections() {
        return catalogQueryService.listCollections();
    }
}
