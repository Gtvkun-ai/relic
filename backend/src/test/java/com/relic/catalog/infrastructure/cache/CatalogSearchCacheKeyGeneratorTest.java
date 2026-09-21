package com.relic.catalog.infrastructure.cache;

import com.relic.catalog.application.CatalogQuery;
import com.relic.catalog.application.CatalogQueryService;
import com.relic.catalog.application.CatalogSort;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogSearchCacheKeyGeneratorTest {

    private final CatalogSearchCacheKeyGenerator generator = new CatalogSearchCacheKeyGenerator();

    @Test
    void equivalentQuerySemanticsProduceTheSameCompactKey() throws Exception {
        var searchMethod = CatalogQueryService.class.getMethod("search", CatalogQuery.class);

        var first = new CatalogQuery(
                " Moon ",
                "print-editions",
                new BigDecimal("690000.0"),
                new BigDecimal("900000.00"),
                0,
                12,
                CatalogSort.PRICE_ASC
        );
        var second = new CatalogQuery(
                "moon",
                "print-editions",
                new BigDecimal("690000.00"),
                new BigDecimal("900000"),
                0,
                12,
                CatalogSort.PRICE_ASC
        );

        var firstKey = generator.generate(this, searchMethod, first).toString();
        var secondKey = generator.generate(this, searchMethod, second).toString();

        assertThat(firstKey)
                .isEqualTo(secondKey)
                .hasSize(64)
                .matches("[0-9a-f]{64}");
    }

    @Test
    void paginationAndSortRemainPartOfTheCacheIdentity() throws Exception {
        var searchMethod = CatalogQueryService.class.getMethod("search", CatalogQuery.class);

        var base = new CatalogQuery("moon", null, null, null, 0, 12, CatalogSort.NEWEST);
        var otherPage = new CatalogQuery("moon", null, null, null, 1, 12, CatalogSort.NEWEST);
        var otherSort = new CatalogQuery("moon", null, null, null, 0, 12, CatalogSort.PRICE_ASC);

        var baseKey = generator.generate(this, searchMethod, base);

        assertThat(generator.generate(this, searchMethod, otherPage)).isNotEqualTo(baseKey);
        assertThat(generator.generate(this, searchMethod, otherSort)).isNotEqualTo(baseKey);
    }
}
