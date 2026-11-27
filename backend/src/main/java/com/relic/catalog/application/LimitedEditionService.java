package com.relic.catalog.application;

import com.relic.catalog.LimitedEditions;
import com.relic.catalog.certificate.CertificateItem;
import com.relic.catalog.certificate.CertificateRepository;
import com.relic.catalog.drop.DropRepository;
import com.relic.catalog.infrastructure.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;

@Service
@Transactional(propagation = Propagation.MANDATORY)
class LimitedEditionService implements LimitedEditions {
    private final ProductRepository products;
    private final DropRepository drops;
    private final CertificateRepository certificates;

    LimitedEditionService(ProductRepository products, DropRepository drops, CertificateRepository certificates) {
        this.products = products;
        this.drops = drops;
        this.certificates = certificates;
    }

    @Override
    public java.util.Optional<Policy> lockPolicy(UUID productId) {
        var locked = products.findLockedById(productId);
        if (locked.isEmpty()) return java.util.Optional.empty();
        var product = locked.get();
        var drop = drops.findByProductId(productId);
        if (drop.isEmpty()) return java.util.Optional.of(new Policy(product.getEditionSize(), null, null, null, true));
        var d = drop.get();
        // Các Drop cũ có thể nhỏ hơn editionSize; không bao giờ cho vượt giới hạn nhỏ hơn.
        int cap = product.getEditionSize() == null ? d.getEditionSize() : Math.min(product.getEditionSize(), d.getEditionSize());
        return java.util.Optional.of(new Policy(cap, d.getPerAccountLimit(), d.getOpensAt(), d.getClosesAt(),
                d.isCheckoutEnabled()));
    }

    @Override
    public void issue(UUID productId, UUID orderId, UUID ownerId, int quantity) {
        var policy = lockPolicy(productId).orElseThrow(() -> new IllegalStateException("Không tìm thấy sản phẩm để cấp chứng nhận"));
        if (policy.editionSize() == null) return; // Sản phẩm thông thường không cần certificate.
        int cap = policy.editionSize();
        var issued = certificates.findByProductId(productId);
        long already = issued.stream().filter(c -> orderId.equals(c.getOrderId())).count();
        if (already == quantity) return; // Gọi lại không phát hành thêm.
        if (already != 0 || issued.size() + (long) quantity > cap)
            throw new IllegalStateException("Dữ liệu chứng nhận không nhất quán hoặc đã hết serial");
        var used = new HashSet<Integer>();
        for (var c : issued) {
            // Hỗ trợ serial V11 dạng 042/100; không tái sử dụng số đã phát hành.
            String[] parts = c.getSerialNumber().split("/", -1);
            try {
                int number = Integer.parseInt(parts[0]);
                if (parts.length != 2 || number < 1 || number > cap || Integer.parseInt(parts[1]) != cap || !used.add(number))
                    throw new IllegalStateException("Serial V11 không hợp lệ; cần đối soát trước khi cấp mới");
            } catch (NumberFormatException ex) { throw new IllegalStateException("Serial V11 không hợp lệ", ex); }
        }
        int next = 1;
        for (int i = 0; i < quantity; i++) {
            while (used.contains(next)) next++;
            String serial = String.format(Locale.ROOT, "%0" + Math.max(3, String.valueOf(cap).length()) + "d/%d", next, cap);
            certificates.save(CertificateItem.issue(orderId, productId, ownerId, serial));
            used.add(next);
        }
        // Khóa Product + unique(product_id, serial_number) bảo vệ cả khi nhiều request xác nhận cùng lúc.
        certificates.flush();
    }
}
