package com.relic.catalog.infrastructure;

import com.relic.catalog.domain.Product;
import com.relic.catalog.domain.ProductCollection;
import com.relic.catalog.application.CatalogCacheNames;
import com.relic.catalog.drop.DropItem;
import com.relic.catalog.drop.DropRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.cache.CacheManager;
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
    private final CacheManager cacheManager;

    public LocalCatalogDemoData(
            ProductRepository productRepository,
            ProductCollectionRepository collectionRepository,
            DropRepository dropRepository,
            CacheManager cacheManager
    ) {
        this.productRepository = productRepository;
        this.collectionRepository = collectionRepository;
        this.dropRepository = dropRepository;
        this.cacheManager = cacheManager;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // Bộ catalog lõi chỉ tạo khi DB demo hoàn toàn mới. Catalog sản phẩm tham khảo
        // được seed riêng theo slug để bổ sung được vào DB demo đã có dữ liệu.
        if (productRepository.count() == 0 && collectionRepository.count() == 0) {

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

        seedReferenceProducts();
        archiveRemovedDemoProducts();
        clearCatalogCaches();
    }

    private void clearCatalogCaches() {
        List.of(CatalogCacheNames.SEARCH, CatalogCacheNames.PRODUCT, CatalogCacheNames.COLLECTIONS)
                .forEach(name -> {
                    var cache = cacheManager.getCache(name);
                    if (cache != null) cache.clear();
                });
    }

    private void archiveRemovedDemoProducts() {
        var slugs = List.of(
                "field-recorder-miniature",
                "signal-fragment-03",
                "obsidian-relay-model",
                "moon-phase-field-notes"
        );
        var removedProducts = slugs.stream()
                .map(productRepository::findBySlug)
                .flatMap(java.util.Optional::stream)
                .toList();

        removedProducts.forEach(Product::archive);
        var productIds = removedProducts.stream().map(Product::getId).toList();
        if (!productIds.isEmpty()) {
            // Các Drop demo của sản phẩm đã gỡ cũng không còn xuất hiện trên storefront.
            dropRepository.deleteAll(dropRepository.findByProductIdIn(productIds));
        }
        List.of("archive-objects", "print-editions").stream()
                .map(collectionRepository::findBySlug)
                .flatMap(java.util.Optional::stream)
                .forEach(ProductCollection::deactivate);
    }

    private void seedReferenceProducts() {
        var popCulture = getOrCreateCollection("mondo-reference", "Pop Culture Collectibles",
                "Bộ sưu tập tham khảo trong catalog demo RELIC.");
        var animation = getOrCreateCollection("animated-icons", "Animated Icons",
                "Nhân vật và bộ sưu tập từ các tác phẩm hoạt hình.");
        var comics = getOrCreateCollection("comic-universe", "Comic Universe",
                "Nhân vật và vật phẩm sưu tầm lấy cảm hứng từ truyện tranh.");
        var kaiju = getOrCreateCollection("kaiju-classics", "Kaiju Classics",
                "Các nhân vật kaiju và tokusatsu kinh điển.");
        var posters = getOrCreateCollection("poster-editions", "Poster Editions",
                "Poster in lụa phiên bản giới hạn, được phân loại riêng trong catalog.");

        saveReferenceProductIfMissing("mondo-adventure-time-marceline-bubblegum",
                "Adventure Time - Marceline and Princess Bubblegum Figure Set - Limited Edition",
                "$155 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "4030000.00", popCulture);
        saveReferenceProductIfMissing("mondo-tmnt-michelangelo-timed-edition",
                "Teenage Mutant Ninja Turtles - Michelangelo 1/6 Scale Figure - Timed Edition",
                "$250 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "6500000.00", popCulture);
        saveReferenceProductIfMissing("mondo-gargoyles-goliath-limited-edition",
                "Gargoyles - Goliath 1/6 Scale Figure - Limited Edition",
                "$350 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "9100000.00", popCulture);
        saveReferenceProductIfMissing("mondo-galactus-comic-deco",
                "Galactus Soft Vinyl Figure - Comic Deco Variant",
                "$190 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "4940000.00", popCulture);

        saveReferenceProductIfMissing("goofy-powerline-max-figure-set",
                "A Goofy Movie - Powerline, Max & Goofy Figure Set - Limited Edition",
                "$160 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "4160000.00", animation);
        saveReferenceProductIfMissing("xmen-beast-figure-limited",
                "X-Men: The Animated Series - Beast 1/6 Scale Figure - Limited Edition",
                "$255 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "6630000.00", animation);
        saveReferenceProductIfMissing("superman-animated-series-figure",
                "Superman: The Animated Series - Superman 1/6 Scale Figure",
                "$235 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "6110000.00", animation);
        saveReferenceProductIfMissing("over-garden-wall-chapter-2-set",
                "Over the Garden Wall Figure Set - Chapter 2",
                "$120 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "3120000.00", animation);

        saveReferenceProductIfMissing("harley-quinn-poison-ivy-figure-set",
                "Harley Quinn & Poison Ivy 1/12 Scale Figure Set - Limited Edition",
                "$150 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "3900000.00", comics);
        saveReferenceProductIfMissing("batman-two-face-figure-limited",
                "Batman: The Animated Series - Two-Face 1/6 Scale Figure - Limited Edition",
                "$235 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "6110000.00", comics);
        saveReferenceProductIfMissing("doctor-doom-soft-vinyl-comic-deco",
                "Doctor Doom Soft Vinyl Figure - Comic Deco Variant",
                "$185 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "4810000.00", comics);

        saveReferenceProductIfMissing("ultraman-jirahs-soft-vinyl",
                "Ultraman - Jirahs Soft Vinyl Figure",
                "$190 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "4940000.00", kaiju);
        saveReferenceProductIfMissing("ultraman-soft-vinyl-1966",
                "Ultraman Soft Vinyl Figure - 1966",
                "$120 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "3120000.00", kaiju);
        saveReferenceProductIfMissing("godzilla-hedorah-soft-vinyl-set",
                "Godzilla and Hedorah Soft Vinyl Figure Set",
                "$250 USD. Giá quy đổi demo theo mức cố định 26.000 VND/USD; kho 12 bản là dữ liệu mô phỏng.",
                "6500000.00", kaiju);

        saveReferenceProductIfMissing("adventure-time-poster-timed-edition",
                "Adventure Time Poster - Timed Edition",
                "$65 USD. Poster in lụa tham khảo; giá quy đổi demo theo mức cố định 26.000 VND/USD, kho 12 bản chỉ để minh họa.",
                "1690000.00", posters);
        saveReferenceProductIfMissing("street-fighter-poster",
                "Street Fighter Poster",
                "$90 USD. Poster in lụa tham khảo; giá quy đổi demo theo mức cố định 26.000 VND/USD, kho 12 bản chỉ để minh họa.",
                "2340000.00", posters);
        saveReferenceProductIfMissing("ultraman-vs-jirahs-poster",
                "Ultraman vs. Jirahs Poster",
                "$90 USD. Poster in lụa tham khảo; giá quy đổi demo theo mức cố định 26.000 VND/USD, kho 12 bản chỉ để minh họa.",
                "2340000.00", posters);
        saveReferenceProductIfMissing("godzilla-minus-one-poster",
                "Godzilla Minus One Poster - Timed Edition",
                "$90 USD. Poster in lụa tham khảo; giá quy đổi demo theo mức cố định 26.000 VND/USD, kho 12 bản chỉ để minh họa.",
                "2340000.00", posters);

        seedReferenceStories();
    }

    /**
     * Gắn "câu chuyện/nguồn gốc" do người bán tự viết cho một số vật phẩm tham khảo.
     * Idempotent: chỉ ghi khi story còn trống, nên seed lại trên DB demo cũ không ghi đè.
     * Nội dung hoàn toàn do con người soạn (không AI), nói về bản chất ấn bản/sưu tầm,
     * không bịa số liệu hay ngày tháng có thật.
     */
    private void seedReferenceStories() {
        setStoryIfMissing("godzilla-hedorah-soft-vinyl-set",
                "Bộ đôi Godzilla và Hedorah được đổ mềm theo lối soft vinyl cổ điển, tôn trọng dáng vật phẩm "
                        + "nguyên bản thời kỳ tokusatsu. Mình giữ bản này vì phần phối màu khói ở Hedorah "
                        + "cho ra sắc độ khác nhau trên từng lượt đổ, gần như không con nào giống con nào. "
                        + "Đặt cạnh nhau, đây là cặp hiếm khi đủ bộ trên kệ người chơi.");
        setStoryIfMissing("ultraman-soft-vinyl-1966",
                "Tạo hình Ultraman theo thiết kế 1966 — vai rộng, đường gân sơn tay thô mộc đúng tinh thần soft "
                        + "vinyl đời đầu. Chỗ đáng giá nằm ở lớp sơn mặt: chỉ một nét lệch nhỏ là thần thái đổi hẳn, "
                        + "nên bản lên nước chuẩn luôn được người chơi để dành. Một món nền tảng cho bất kỳ kệ kaiju nào.");
        setStoryIfMissing("ultraman-jirahs-soft-vinyl",
                "Jirahs là con quái vật 'khoác áo choàng' nổi tiếng vì chi tiết chế lại từ bộ giáp khủng long cũ, "
                        + "và bản soft vinyl này cố tình giữ lại nét chắp vá đó. Mình thích nó vì phần vảy lưng đổ dày, "
                        + "cầm nặng tay hơn mấy bản tái dựng sau này. Đây là lựa chọn của người sưu tầm thích sự thô ráp nguyên bản.");
        setStoryIfMissing("street-fighter-poster",
                "Poster Street Fighter in lụa theo từng lớp màu tách riêng, nên mảng tối lên rất sâu mà không bị bệt. "
                        + "Bản in lụa giới hạn kiểu này không tái bản, mực đứng màu lâu và bắt sáng khác hẳn in offset. "
                        + "Treo khung là thấy ngay chất 'arcade' của thời kỳ đối kháng kinh điển.");
        setStoryIfMissing("batman-two-face-figure-limited",
                "Two-Face tỉ lệ 1/6 chơi đúng vào nửa sáng–nửa tối: phần điêu khắc gương mặt hỏng được làm tỉ mỉ đến "
                        + "từng vết nứt, đối lập hẳn nửa còn lại chỉn chu. Mình đánh giá cao bản này vì khâu sơn chuyển "
                        + "giữa hai nửa rất khó căn, lệch một chút là mất chất nhân vật. Ấn bản giới hạn, hợp kệ trưng tâm điểm.");
        setStoryIfMissing("harley-quinn-poison-ivy-figure-set",
                "Bộ đôi Harley Quinn và Poison Ivy ở tỉ lệ 1/12 được tạo dáng để đứng ăn ý với nhau, không phải hai "
                        + "tượng rời ghép lại. Điểm mình thích là tông màu đỏ-đen của Harley đặt cạnh sắc xanh thực vật của Ivy "
                        + "làm cả cụm nổi bật trên kệ. Đủ bộ mới ra được câu chuyện, nên lẻ con thì khó mà thay thế.");
    }

    private void setStoryIfMissing(String slug, String story) {
        productRepository.findBySlug(slug).ifPresent(product -> {
            if (product.getStory() == null) {
                product.updateStory(story);
                productRepository.save(product);
            }
        });
    }

    private ProductCollection getOrCreateCollection(String slug, String name, String description) {
        return collectionRepository.findBySlug(slug)
                .map(collection -> {
                    collection.updateDetails(name, description);
                    return collection;
                })
                .orElseGet(() -> collectionRepository.save(ProductCollection.active(slug, name, description)));
    }

    private void saveReferenceProductIfMissing(String slug, String name, String description,
            String demoPrice, ProductCollection collection) {
        if (productRepository.existsBySlug(slug)) {
            return;
        }
        productRepository.save(Product.active(
                slug, name, description, new BigDecimal(demoPrice), "VND", collection, true, 12
        ));
    }
}
