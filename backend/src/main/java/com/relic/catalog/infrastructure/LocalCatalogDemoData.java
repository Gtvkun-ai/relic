package com.relic.catalog.infrastructure;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.drop.DropItem;
import com.relic.catalog.drop.DropRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
@Profile("local")
public class LocalCatalogDemoData implements ApplicationRunner {

    private final ProductRepository productRepository;
    private final ProductCollectionRepository collectionRepository;
    private final DropRepository dropRepository;

    public LocalCatalogDemoData(
            ProductRepository productRepository,
            ProductCollectionRepository collectionRepository,
            DropRepository dropRepository
    ) {
        this.productRepository = productRepository;
        this.collectionRepository = collectionRepository;
        this.dropRepository = dropRepository;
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

        var moon = productRepository.save(Product.active(
                "moon-phase-field-notes",
                "Moon Phase Field Notes",
                "A numbered notebook edition built around lunar observation fragments.",
                new BigDecimal("690000.00"),
                "VND",
                printEditions,
                true,
                120
        ));
        var obsidian = productRepository.save(Product.active(
                "obsidian-relay-model",
                "Obsidian Relay Model",
                "A compact display object inspired by obsolete relay hardware and black glass.",
                new BigDecimal("1490000.00"),
                "VND",
                archiveObjects,
                true,
                60
        ));
        productRepository.save(Product.active(
                "signal-fragment-03",
                "Signal Fragment No. 03",
                "Layered archival print with registration marks, notes and a serialized plate number.",
                new BigDecimal("420000.00"),
                "VND",
                printEditions,
                true,
                250
        ));
        productRepository.save(Product.active(
                "field-recorder-miniature",
                "Field Recorder Miniature",
                "Desk-scale resin interpretation of a field recorder recovered from the RELIC archive.",
                new BigDecimal("980000.00"),
                "VND",
                archiveObjects,
                true,
                80
        ));

        var now = Instant.now();
        dropRepository.saveAll(List.of(
                DropItem.create(
                        "moon-phase-drop-01",
                        "Moon Phase Archive Drop — Batch 01",
                        "Đợt mở bán đầu tiên của bộ sổ tay nghiên cứu chu kỳ mặt trăng. Số lượng giới hạn 120 bản có đánh số.",
                        moon.getId(),
                        120,
                        2,
                        now.minus(2, ChronoUnit.DAYS),
                        now.plus(5, ChronoUnit.DAYS)
                ),
                DropItem.create(
                        "obsidian-relay-midnight-drop",
                        "Obsidian Relay — Midnight Archive Drop",
                        "Phiên bản giới hạn 60 hiện vật đúc kính đen tuyền. Mở bán giới hạn theo khung giờ.",
                        obsidian.getId(),
                        60,
                        1,
                        now.plus(3, ChronoUnit.DAYS),
                        now.plus(10, ChronoUnit.DAYS)
                )
        ));
    }
}
