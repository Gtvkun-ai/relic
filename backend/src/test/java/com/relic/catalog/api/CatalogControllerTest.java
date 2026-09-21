package com.relic.catalog.api;

import com.relic.catalog.application.CatalogModels.CatalogPage;
import com.relic.catalog.application.CatalogModels.CollectionSummary;
import com.relic.catalog.application.CatalogModels.ProductSummary;
import com.relic.catalog.application.CatalogQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CatalogController.class)
@AutoConfigureMockMvc(addFilters = false)
class CatalogControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogQueryService catalogQueryService;

    @Test
    void exposesPaginatedPublicCatalog() throws Exception {
        var product = new ProductSummary(
                UUID.randomUUID(),
                "artifact-01",
                "Artifact 01",
                "A catalog test item",
                new BigDecimal("120000.00"),
                "VND",
                "ACTIVE",
                new CollectionSummary("archive", "Archive", "Archive collection"),
                true,
                20
        );
        when(catalogQueryService.search(any())).thenReturn(
                new CatalogPage(List.of(product), 0, 12, 1, 1, true, true)
        );

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].slug").value("artifact-01"))
                .andExpect(jsonPath("$.items[0].collection.slug").value("archive"));
    }
}
