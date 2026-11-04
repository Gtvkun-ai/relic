package com.relic.catalog.drop;

import com.relic.catalog.certificate.CertificateItem;
import com.relic.catalog.certificate.CertificateRepository;
import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.infrastructure.ProductCollectionRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class DropAndCertificateIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private DropRepository dropRepository;
    @Autowired private CertificateRepository certificateRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductCollectionRepository collectionRepository;

    private Product product;

    @BeforeEach
    void setup() {
        certificateRepository.deleteAllInBatch();
        dropRepository.deleteAllInBatch();
        productRepository.deleteAllInBatch();
        collectionRepository.deleteAllInBatch();

        var collection = collectionRepository.save(ProductCollection.active("archive", "Archive", "Test"));
        product = productRepository.save(Product.active(
                "relic-drop-art", "Relic Drop Art", "Test Description",
                BigDecimal.valueOf(500000), "VND", collection, true, 100
        ));
    }

    @Test
    void publicCanListDropsAndReadStatus() throws Exception {
        var now = Instant.now();
        dropRepository.save(DropItem.create(
                "drop-live-test", "Drop Live", "A live limited drop",
                product.getId(), 100, 2,
                now.minus(1, ChronoUnit.DAYS), now.plus(2, ChronoUnit.DAYS)
        ));

        mockMvc.perform(get("/api/v1/drops"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("drop-live-test"))
                .andExpect(jsonPath("$[0].status").value("LIVE"))
                .andExpect(jsonPath("$[0].editionSize").value(100));
    }

    @Test
    void scheduledDropShowsScheduledStatus() throws Exception {
        var now = Instant.now();
        dropRepository.save(DropItem.create(
                "drop-upcoming", "Upcoming Drop", "Opens tomorrow",
                product.getId(), 50, 1,
                now.plus(1, ChronoUnit.DAYS), now.plus(3, ChronoUnit.DAYS)
        ));

        mockMvc.perform(get("/api/v1/drops/{slug}", "drop-upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("drop-upcoming"))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.perAccountLimit").value(1));
    }

    @Test
    void certificateVerificationReturnsValidSerialNumber() throws Exception {
        var orderId = UUID.randomUUID();
        var ownerId = UUID.randomUUID();
        var cert = certificateRepository.save(CertificateItem.issue(orderId, product.getId(), ownerId, "042/100"));

        mockMvc.perform(get("/api/v1/certificates/{token}", cert.getToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.serialNumber").value("042/100"))
                .andExpect(jsonPath("$.productName").value("Relic Drop Art"));
    }
}

