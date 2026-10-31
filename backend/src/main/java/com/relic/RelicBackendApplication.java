package com.relic;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Entry point duy nhất của RELIC backend.
 *
 * <p><strong>V6 - vì sao có {@link EnableAsync}?</strong></p>
 *
 * <p>Spring Modulith {@code @ApplicationModuleListener} được meta-annotate bằng {@code @Async},
 * {@code @TransactionalEventListener} và một transaction {@code REQUIRES_NEW}. Vì vậy listener tích hợp module
 * không chạy bên trong request thread/transaction gốc của Ordering. Transaction gốc chỉ cần hoàn thành nghiệp vụ
 * cốt lõi (Order + Cart + Inventory + ghi Event Publication Registry), sau đó listener phụ mới chạy bất đồng bộ.</p>
 *
 * <p>Điều này có hai tác dụng kiến trúc rất quan trọng:</p>
 * <ol>
 *     <li>Notification lỗi không được phép làm rollback một order đã checkout/confirm hợp lệ.</li>
 *     <li>Ordering không cần import service/repository của Notification; hai module giao tiếp bằng business event.</li>
 * </ol>
 *
 * <p>Lưu ý: {@code @EnableAsync} không tự làm event "bền". Độ bền đến từ Spring Modulith Event Publication
 * Registry (V6 dùng JDBC registry). Registry ghi publication trong transaction gốc và chỉ đánh dấu COMPLETED
 * sau khi listener xử lý thành công.</p>
 */
@EnableAsync
@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
public class RelicBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(RelicBackendApplication.class, args);
    }
}
