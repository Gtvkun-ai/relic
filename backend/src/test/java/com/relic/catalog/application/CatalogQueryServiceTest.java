package com.relic.catalog.application;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.domain.ProductStatus;
import com.relic.catalog.infrastructure.ProductAttributeRepository;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductImageRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CatalogQueryServiceTest {

    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final ProductCollectionRepository collectionRepository = mock(ProductCollectionRepository.class);
    private final ProductImageRepository imageRepository = mock(ProductImageRepository.class);
    private final ProductAttributeRepository attributeRepository = mock(ProductAttributeRepository.class);
    private final CatalogQueryService service = new CatalogQueryService(
            productRepository, collectionRepository, imageRepository, attributeRepository
    );

    @Test
    void returnsOnlyMappedCatalogDataFromRepository() {
        var collection = ProductCollection.active("archive", "Archive", "Archive collection");
        var product = Product.active(
                "artifact-01",
                "Artifact 01",
                "A test artifact",
                new BigDecimal("120000.00"),
                "VND",
                collection,
                true,
                20
        );
        var pageable = PageRequest.of(0, 12, CatalogSort.NEWEST.springSort());

        when(productRepository.searchVisible(
                eq(ProductStatus.ACTIVE), eq(null), eq(null), eq(null), eq(null), any()
        )).thenReturn(new PageImpl<>(List.of(product), pageable, 1));

        var result = service.search(new CatalogQuery(null, null, null, null, 0, 12, CatalogSort.NEWEST));

        assertThat(result.totalItems()).isEqualTo(1);
        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.slug()).isEqualTo("artifact-01");
            assertThat(item.collection().slug()).isEqualTo("archive");
            assertThat(item.editionSize()).isEqualTo(20);
        });
    }

    @Test
    void findsActiveProductBySlug() {
        var product = Product.active(
                "artifact-02",
                "Artifact 02",
                "Another artifact",
                BigDecimal.TEN,
                "VND",
                null,
                false,
                null
        );
        when(productRepository.findBySlugAndStatus("artifact-02", ProductStatus.ACTIVE))
                .thenReturn(Optional.of(product));

        assertThat(service.findBySlug("artifact-02").name()).isEqualTo("Artifact 02");
    }
}
