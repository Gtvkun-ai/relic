/**
 * Public integration events phát ra từ Ordering.
 *
 * <p>Package này được khai báo thành named interface {@code ordering::events}. Nhờ vậy module khác chỉ được
 * phụ thuộc vào contract event công khai, thay vì import entity/service/repository nội bộ của Ordering.</p>
 *
 * <p><strong>Quy tắc quan trọng:</strong> event ở đây là fact đã xảy ra, không phải command yêu cầu module khác
 * phải làm gì. Ví dụ {@code OrderPlaced} nghĩa là "order đã được đặt", không phải "hãy gửi email".</p>
 */
@org.springframework.modulith.NamedInterface("events")
package com.relic.ordering.events;
