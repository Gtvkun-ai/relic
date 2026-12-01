# RELIC — Kịch bản Demo Microservice Resilience

> Mục đích: chứng minh microservice **có công dụng thật** (không làm màu) — tách ra để
> hệ thống chịu lỗi, scale độc lập, deploy độc lập; những thứ monolith một-JVM không làm được.
> Tất cả lệnh chạy trong thư mục `infra/`. Đã test thật ngày 01/12/2026, các màn đều PASS.

## Chuẩn bị (trước buổi bảo vệ)

```powershell
# Bật full hệ thống (12 container)
cd infra
docker compose -f docker-compose.yml -f docker-compose.microservices.yml --profile app --profile mail --profile distributed --profile ai up -d

# Xác nhận tất cả healthy
docker ps --format "{{.Names}} | {{.Status}}"
```

Mở sẵn 2 cửa sổ: trình duyệt (link demo / localhost:5173) và terminal.

---

## Màn A — Fail isolation: giết analytics, shop vẫn bán

**Lời dẫn:** "Trong monolith một JVM, nếu module analytics OOM thì sập cả app, mất luôn checkout.
Với microservice, em giết hẳn analytics-service — shop vẫn bán bình thường."

```powershell
docker stop infra-analytics-service-1
```

Rồi thao tác trên web: duyệt sản phẩm, thêm giỏ, đăng nhập → **vẫn chạy**.

**Kết quả đã test:** backend health UP, catalog OK, đăng ký/login OK khi analytics đã Exited.

---

## Màn B — Resilience / fallback: giết AI, assistant tự xuống FILTER

**Lời dẫn:** "AI là service phụ thuộc bên ngoài. Em giết ai-service. Thay vì treo hay lỗi 500,
hệ thống có circuit breaker + fallback: trợ lý tự chuyển sang chế độ lọc Catalog."

```powershell
docker stop infra-ai-service-1
```

Trên web: vào trang chủ, dùng **Collector Assistant**, gõ sở thích → vẫn trả gợi ý,
nhưng nhãn đổi sang "đang dùng bộ lọc Catalog" (mode FILTER).

**Kết quả đã test:** assistant trả `MODE=FILTER`, 3 sản phẩm, không treo, không 500.

```powershell
# Bật lại
docker start infra-ai-service-1
```
Sau ~15s assistant quay lại `MODE=AI` (Gemini thật, 1–3 giây).

---

## Màn C — Scale ngang: 3 instance notification, không gửi trùng

**Lời dẫn:** "Khi tải cao, em scale riêng notification-service lên 3 bản mà không đụng app chính.
Nhờ PostgreSQL SKIP LOCKED, 3 bản cùng đọc hàng đợi email nhưng mỗi email chỉ 1 bản xử lý —
không gửi trùng. Monolith nhân bản cả app sẽ gửi trùng."

```powershell
docker compose -f docker-compose.yml -f docker-compose.microservices.yml --profile app --profile mail --profile distributed --profile ai up -d --no-deps --scale notification-service=3 notification-service

docker ps --filter "name=notification-service" --format "{{.Names}} {{.Status}}"
```

**Kết quả đã test:** 3 container `notification-service-1/2/3` cùng healthy.

```powershell
# Thu về 1 sau khi demo
docker compose -f docker-compose.yml -f docker-compose.microservices.yml --profile app --profile mail --profile distributed --profile ai up -d --no-deps --scale notification-service=1 notification-service
```

---

## Màn D — Self-healing: bật lại service, tự xử lý tiếp việc tồn

**Lời dẫn:** "Khi analytics chết, sự kiện lượt xem không mất — chúng nằm trong Kafka.
Bật lại service, nó consume tiếp từ chỗ dừng. Không mất dữ liệu."

```powershell
docker start infra-analytics-service-1
# Chờ ~20s rồi kiểm tra
docker ps --filter "name=analytics-service" --format "{{.Status}}"
```

**Kết quả đã test:** service Up (healthy) trở lại sau ~20s.

---

## Màn E (tùy chọn) — Database-per-service

**Lời dẫn:** "Mỗi service có database riêng, đúng nguyên tắc database-per-service."

```powershell
# 3 database tách biệt
docker exec relic-postgres psql -U relic -d relic -c "\dt" | Select-Object -First 5
docker exec infra-notification-db-1 psql -U relic -d relic_notification -c "\dt"
docker exec infra-analytics-db-1 psql -U relic -d relic_analytics -c "\dt"
```

---

## Câu trả lời khi hội đồng hỏi "sao không dùng monolith?"

> "Em bắt đầu bằng **modular monolith** vì đúng quy mô này nó tốt hơn — ít hạ tầng, không
> network overhead. Nhưng em dựng ranh giới module rõ bằng **Spring Modulith**, nên khi cần
> scale thì tách được mà không phải viết lại. Em tách đúng 2 module **side-effect**
> (notification, analytics) — chúng không nằm trong luồng giao dịch nên tách an toàn, có
> **CutoverGuard** chống double-processing. Đây là năng lực tách khi cần, không phải tách bừa."

Thông điệp: hiểu CẢ HAI, biết KHI NÀO dùng cái nào.

---

## Khôi phục về trạng thái bình thường sau demo

```powershell
docker compose -f docker-compose.yml -f docker-compose.microservices.yml --profile app --profile mail --profile distributed --profile ai up -d
docker ps --format "{{.Names}} | {{.Status}}"   # tất cả phải healthy
```
