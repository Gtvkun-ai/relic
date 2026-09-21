# ADR-0001: RELIC dùng Modular Monolith

- Status: Accepted
- Date: 2026-09-19

## Context

Repo đang ở giai đoạn foundation và sẽ được nhiều thành viên phát triển song song. Nếu chỉ chia package theo `controller/service/repository` toàn hệ thống, boundary nghiệp vụ sẽ rất nhanh bị hòa lẫn.

## Decision

RELIC dùng modular monolith với Spring Modulith 2.1.x. Module được phát hiện bằng `explicitly-annotated` và verify trong test.

Không tích hợp source Shopizer/PetClinic vào repo. Chúng chỉ là nguồn tham khảo. Dependency framework chính thống có thể được thêm khi giải quyết một use-case thật.

## Consequences

### Tốt

- Một process và một DB nên vận hành đơn giản cho đồ án.
- Boundary business rõ và có test enforce.
- Có đường tiến hóa sang event-driven/microservice sau này mà không phải giả vờ đang có nhu cầu scale từ ngày đầu.

### Trade-off

- Team phải tôn trọng ownership giữa module dù cùng một database.
- Một số cross-module flow cần facade/event thay vì gọi thẳng repository của module khác.
