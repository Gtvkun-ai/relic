package com.relic.catalog.infrastructure;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Component
@Profile("local")
public class LocalCatalogDemoData implements ApplicationRunner {

    private final ProductRepository productRepository;
    private final ProductCollectionRepository collectionRepository;

    public LocalCatalogDemoData(
            ProductRepository productRepository,
            ProductCollectionRepository collectionRepository
    ) {
        this.productRepository = productRepository;
        this.collectionRepository = collectionRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // Seed chỉ tồn tại ở profile local và chỉ chạy khi catalog đang rỗng.
        // Không đưa demo data vào Flyway để migration production luôn thuần schema.
        if (productRepository.count() > 0 || collectionRepository.count() > 0) {
            return;
        }

        var archiveObjects = collectionRepository.save(ProductCollection.active(
                "archive-objects",
                "Archive Objects",
                "Small objects, fragments and replicas presented as pieces of a larger archive."
        ));
        var printEditions = collectionRepository.save(ProductCollection.active(
                "print-editions",
                "Print Editions",
                "Numbered paper editions and field-note artifacts."
        ));

        productRepository.saveAll(List.of(
                Product.active(
                        "moon-phase-field-notes",
                        "Moon Phase Field Notes",
                        "A numbered notebook edition built around lunar observation fragments.",
                        new BigDecimal("690000.00"),
                        "VND",
                        printEditions,
                        true,
                        120
                ),
                Product.active(
                        "obsidian-relay-model",
                        "Obsidian Relay Model",
                        "A compact display object inspired by obsolete relay hardware and black glass.",
                        new BigDecimal("1490000.00"),
                        "VND",
                        archiveObjects,
                        true,
                        60
                ),
                Product.active(
                        "signal-fragment-03",
                        "Signal Fragment No. 03",
                        "Layered archival print with registration marks, notes and a serialized plate number.",
                        new BigDecimal("420000.00"),
                        "VND",
                        printEditions,
                        true,
                        250
                ),
                Product.active(
                        "field-recorder-miniature",
                        "Field Recorder Miniature",
                        "Desk-scale resin interpretation of a field recorder recovered from the RELIC archive.",
                        new BigDecimal("980000.00"),
                        "VND",
                        archiveObjects,
                        true,
                        80
                )
        ));
    }
}
