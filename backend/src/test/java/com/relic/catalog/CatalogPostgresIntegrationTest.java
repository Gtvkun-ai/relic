package com.relic.catalog;

import com.relic.catalog.application.CatalogQuery;
import com.relic.catalog.application.CatalogQueryService;
import com.relic.catalog.application.CatalogSort;
import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import com.relic.identity.IdentityContext;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test thật của Catalog: Flyway + PostgreSQL + Hibernate/JPA + service.
 *
 * <p>Không mock repository. Nếu migration, mapping hoặc JPQL lệch PostgreSQL thật,
 * test này phải fail.</p>
 */
@ApplicationModuleTest
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class CatalogPostgresIntegrationTest {

    @Autowired
    private CatalogQueryService catalogQueryService;

    @Autowired
    private com.relic.catalog.application.CollectorAssistant assistant;

    @Autowired
    private CatalogProducts catalogProducts;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductCollectionRepository collectionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private IdentityContext identityContext;

    @BeforeEach
    void cleanCatalog() {
        // Xóa child trước parent để tôn trọng FK products -> product_collections.
        productRepository.deleteAllInBatch();
        collectionRepository.deleteAllInBatch();
    }

    @Test
    void startsRealPostgresAndAppliesAllFlywayMigrations() {
        var databaseVersion = jdbcTemplate.queryForObject("select version()", String.class);
        var appliedVersions = jdbcTemplate.queryForList(
                "select version from flyway_schema_history where success = true order by installed_rank",
                String.class
        );

        assertThat(databaseVersion).contains("PostgreSQL 17");
        assertThat(appliedVersions).contains("1", "2", "3");

        // V2 table phải thực sự tồn tại, dù test đang bootstrap riêng Catalog module.
        var inventoryTable = jdbcTemplate.queryForObject(
                "select to_regclass('public.inventory_items')::text",
                String.class
        );
        assertThat(inventoryTable).isEqualTo("inventory_items");
    }

    @Test
    void searchUsesRealJpaQueryAndMapsLazyCollectionInsideTransaction() {
        var print = collectionRepository.save(ProductCollection.active(
                "print-editions",
                "Print Editions",
                "Numbered paper editions"
        ));
        var archive = collectionRepository.save(ProductCollection.active(
                "archive-objects",
                "Archive Objects",
                "Physical archive objects"
        ));

        productRepository.saveAllAndFlush(List.of(
                Product.active(
                        "moon-field-notes",
                        "Moon Field Notes",
                        "Lunar observation notebook",
                        new BigDecimal("690000.00"),
                        "VND",
                        print,
                        true,
                        120
                ),
                Product.active(
                        "moon-relay-model",
                        "Moon Relay Model",
                        "Black glass relay object",
                        new BigDecimal("1490000.00"),
                        "VND",
                        archive,
                        true,
                        60
                ),
                Product.active(
                        "signal-fragment",
                        "Signal Fragment",
                        "Serialized archival plate",
                        new BigDecimal("420000.00"),
                        "VND",
                        print,
                        true,
                        250
                )
        ));

        var result = catalogQueryService.search(new CatalogQuery(
                "moon",
                "print-editions",
                new BigDecimal("500000.00"),
                new BigDecimal("800000.00"),
                0,
                12,
                CatalogSort.PRICE_ASC
        ));

        assertThat(result.totalItems()).isEqualTo(1);
        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.slug()).isEqualTo("moon-field-notes");
            assertThat(item.price()).isEqualByComparingTo("690000.00");
            assertThat(item.collection().slug()).isEqualTo("print-editions");
            assertThat(item.limitedEdition()).isTrue();
            assertThat(item.editionSize()).isEqualTo(120);
        });
    }

    @Test
    void publicCatalogContractDoesNotLeakJpaEntityToInventory() {
        var collection = collectionRepository.save(ProductCollection.active(
                "archive",
                "Archive",
                "Archive objects"
        ));
        var product = productRepository.saveAndFlush(Product.active(
                "limited-object",
                "Limited Object",
                "Only twelve units exist",
                new BigDecimal("1200000.00"),
                "VND",
                collection,
                true,
                12
        ));

        var reference = catalogProducts.findActiveProduct(product.getId());

        assertThat(reference).isPresent();
        assertThat(reference.orElseThrow().id()).isEqualTo(product.getId());
        assertThat(reference.orElseThrow().limitedEdition()).isTrue();
        assertThat(reference.orElseThrow().editionSize()).isEqualTo(12);
    }

    @Test
    void v17FallbackUsesOnlyActiveLimitedVndProductsWithinBudget() {
        var collection = collectionRepository.save(ProductCollection.active("ai-demo", "AI Demo", "Test"));
        var archived = Product.active("archived-ai", "Archived", "Test", new BigDecimal("100"), "VND", collection, true, 10);
        archived.archive();
        productRepository.saveAllAndFlush(List.of(archived,
                Product.active("eligible-ai", "Eligible", "Test", new BigDecimal("900000"), "VND", collection, true, 20),
                Product.active("expensive-ai", "Expensive", "Test", new BigDecimal("2000000"), "VND", collection, true, 10),
                Product.active("regular-ai", "Regular", "Test", new BigDecimal("100000"), "VND", collection, false, null),
                Product.active("usd-ai", "USD", "Test", new BigDecimal("100"), "USD", collection, true, 10)));
        var result = assistant.recommend(new com.relic.catalog.application.CollectorAssistant.Request("Mặt trăng", new BigDecimal("1000000"), true));
        assertThat(result.mode()).isEqualTo("FILTER");
        assertThat(result.products()).extracting(com.relic.catalog.application.CollectorAssistant.Candidate::slug).containsExactly("eligible-ai");
        assertThat(assistant.recommend(new com.relic.catalog.application.CollectorAssistant.Request("Mặt trăng", BigDecimal.ONE, true)).mode()).isEqualTo("NO_MATCH");
    }
}
