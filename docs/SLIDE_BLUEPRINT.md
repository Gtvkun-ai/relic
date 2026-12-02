# RELIC — Blueprint Slide Thuyết Trình (Nguyên Lý → Hệ Quả)

> **Triết lý trình bày:** Không khoe tính năng. Mỗi slide xuất phát từ **một câu hỏi thiết kế**,
> trả lời bằng **đánh đổi đã chọn**, và chỉ ra nó là **hệ quả tất yếu** của một nguyên lý gốc.
> Giám khảo phải thấy: đây không phải người ghép 10 tính năng, mà người **diễn dịch cả hệ thống
> từ 1 tiên đề**. Thẩm mỹ tối giản — nền Obsidian, nhấn vàng đồng, 1 ý/slide, nhiều khoảng thở.

---

## 0. Design System (giữ nguyên, khớp App.css)

| Thành phần | Giá trị | Dùng cho |
|---|---|---|
| Nền chính | `#09090B` Obsidian | Canvas 12 slide |
| Nền thẻ | `#121216` · viền `#2E2A22` | Khung KPI / sơ đồ / code |
| Nhấn | `#C9A96E` (vàng) · `#E4C995` (sáng) | Eyebrow, số lớn, mũi tên, line |
| Chữ chính | `#F3EFE6` Ivory | Tiêu đề, nội dung trọng tâm |
| Chữ phụ | `#9A9AA3` Muted | Caption, label |
| Trạng thái | Xanh `#8EE3A6` · Cam `#F3C96B` · Đỏ `#F28B82` | ACTIVE / PENDING / 429-503 |
| Font tiêu đề | Cormorant Garamond / Playfair Display | Chất sang |
| Font nội dung | Inter | Đọc từ cuối phòng |
| Font kỹ thuật | JetBrains Mono | Endpoint, metric, code |

**3 quy tắc giữ elegant:** 16:9, lề ≥64px · Eyebrow `03 / PRINCIPLE` góc trên bằng JetBrains Mono vàng · chỉ Fade/Morph 0.3s, không hiệu ứng bay nhảy.

---

## XƯƠNG SỐNG CẢ BÀI — Một Tiên Đề, Mọi Thứ Là Hệ Quả

> Toàn bộ bài thuyết trình xoay quanh **một câu**. Nói nó ở slide mở (slide 02/03),
> và quay lại nó ở slide kết. Mọi quyết định kỹ thuật đều treo vào câu này:

> ### 🜚 TIÊN ĐỀ GỐC
> **"Trong hệ bán vật phẩm hữu hạn, TÍNH TOÀN VẸN là bất biến tuyệt đối.
> Mọi thứ phụ trợ là tài nguyên CÓ THỂ HY SINH — miễn hy sinh êm, không kéo sập toàn vẹn."**

Cây suy diễn (đây là linh hồn cả bài — dùng làm slide 03):

```
                 TOÀN VẸN bất biại · PHẦN PHỤ hy sinh được
                               │
        ┌──────────────────────┼──────────────────────┐
        │                      │                      │
   TOÀN VẸN KHO          TOÀN VẸN TIỀN         TOÀN VẸN SỰ KIỆN
   không oversell        không tin client       không mất event
        │                      │                      │
  Optimistic lock        Return ≠ Settle         Outbox trong TX
  + DB constraint        IPN/QueryDR ký HMAC     + SKIP LOCKED
  + sort UUID            (browser không chốt đơn)
        │
        └──────────────── PHẦN PHỤ HY SINH ĐƯỢC ──────────────┐
                               │                               │
                    Cô lập để hy sinh                  Hy sinh có thứ tự
                    → Microservice (notif/              → Timeout ladder
                      analytics/ai tách riêng,           10<13<14<16s
                      DB-per-service)                   → Fail-open (Redis)
                    → Circuit breaker                   → Fallback FILTER (AI)
```

**Thông điệp:** Microservice, optimistic lock, IPN, fail-open... **không phải 6 tính năng rời.**
Chúng là **6 hệ quả bắt buộc** của 1 nguyên lý. Đó là khác biệt giữa "ghép đồ" và "thiết kế hệ thống".

---

## 1. Master Tracker — 12 Slide

| # | Mã | Câu hỏi thiết kế slide trả lời | Thời lượng | Visual | ☐ |
|---|---|---|---|---|---|
| 01 | COVER | — (ấn tượng thẩm mỹ) | 0:30 | Hero #/home | ☐ |
| 02 | AXIOM | *Cái gì được phép hy sinh, cái gì không?* | 0:50 | Tiên đề + 4 rủi ro | ☐ |
| 03 | DERIVE | *Vì sao cả kiến trúc là hệ quả của 1 câu?* | 1:10 | Cây tiên đề→hệ quả | ☐ |
| 04 | CORE-TX | *Optimistic hay Pessimistic? Vì sao?* | 1:15 | Sequence + 3 lớp kho | ☐ |
| 05 | PAYMENT | *Có được tin trình duyệt khi chốt đơn?* | 0:55 | Return ≠ Settle | ☐ |
| 06 | RESILIENCE | *Phần phụ chết thì chuyện gì xảy ra?* | 1:00 | Fail-open + Outbox | ☐ |
| 07 | SPRING-AI | *Làm sao AI chậm/bịa mà không hại hệ thống?* | 1:05 | Timeout ladder + xoay key | ☐ |
| 08 | ADMIN | *Hệ vận hành trọn vòng đời chưa?* | 0:55 | 4 ảnh Admin UI | ☐ |
| 09 | PROOF | *Lấy gì chứng minh, không nói miệng?* | 0:50 | 150 test + resilience | ☐ |
| 10 | DEMO | — (trải nghiệm thật + kill service) | 4:30 | Timeline 5 chặng | ☐ |
| 11 | HONESTY | *Giới hạn thật ở đâu, vì sao chấp nhận?* | 0:40 | 2 cột đánh đổi | ☐ |
| 12 | CLOSING | — (quay lại tiên đề) | 0:20 | Gold mark + 1 câu | ☐ |

Tổng ~8 phút slide + 4-5 phút demo = 12-13 phút.

---

## 2. Nội Dung & Lời Thoại Từng Slide (giọng "tư duy", không "khoe")

### SLIDE 01 — COVER
**Eyebrow:** COLLECTIBLE COMMERCE PLATFORM
**Tiêu đề:** RELIC — Nền tảng thương mại điện tử ấn bản giới hạn
**Phụ:** Spring Boot 4.1 · Java 21 · Spring Modulith · Spring AI · React TS
**Ảnh:** Hero `#/home`
**Thoại:** *"Em trình bày RELIC — nền tảng bán vật phẩm sưu tầm bản giới hạn. Nhưng điều em muốn chứng minh hôm nay không phải 'em làm được bao nhiêu tính năng', mà là **mọi quyết định kỹ thuật trong hệ này đều suy ra từ đúng một nguyên lý**. Em sẽ bắt đầu bằng nguyên lý đó."*

---

### SLIDE 02 — AXIOM (slide quan trọng nhất)
**Eyebrow:** 01 / THE AXIOM
**Trung tâm (chữ lớn, vàng):**
> "Toàn vẹn là bất biến. Phần phụ hy sinh được."

**Dưới, 4 thẻ rủi ro nhỏ — mỗi cái là một "nếu để toàn vẹn vỡ":**
- OVERSELL — 2 người mua bản cuối → bán âm kho
- THANH TOÁN ĐỨT — tin returnUrl → chốt đơn giả
- LỖI DÂY CHUYỀN — mail/AI chậm → treo checkout
- PHÌNH TO — module gọi chéo → không tách được

**Thoại:** *"Bán 12 bản đánh số khác web thường ở một điểm: sai sót về toàn vẹn là KHÔNG thể sửa — bán âm kho một bản giới hạn là mất uy tín vĩnh viễn. Nên em đặt ra một tiên đề làm gốc cho mọi thứ: **tính toàn vẹn — kho, tiền, sự kiện — là bất biến tuyệt đối; còn mọi thứ phụ như AI, cache, mail thì được phép hy sinh, miễn hy sinh êm.** Bốn rủi ro trên là bốn cách tính toàn vẹn có thể vỡ. Toàn bộ kiến trúc sau đây là câu trả lời cho chúng — không phải tính năng em thêm cho vui, mà là hệ quả bắt buộc của tiên đề này."*

---

### SLIDE 03 — DERIVE (cây suy diễn — linh hồn)
**Eyebrow:** 02 / FROM PRINCIPLE TO ARCHITECTURE
**Visual:** Sơ đồ cây (Mermaid) từ tiên đề → 3 nhánh toàn vẹn + 1 nhánh hy sinh (như sơ đồ phần Xương Sống trên).

**3 dòng chốt dưới sơ đồ:**
- **Toàn vẹn** → giữ trong Core, 1 transaction ACID, Spring Modulith khóa biên bằng test.
- **Hy sinh được** → tách notification/analytics/ai thành microservice DB-per-service, cô lập lỗi.
- **Hy sinh êm** → timeout ladder + fail-open + fallback: phần phụ chết, luồng chính không biết.

**Thoại:** *"Đây là cây suy diễn. Từ tiên đề, em KHÔNG chọn microservice vì nó 'hot'. Em để những gì cần toàn vẹn — catalog, order, payment, inventory — nằm chung trong Core để giữ một transaction ACID, ranh giới module được test tự động khóa lại. Em CHỈ tách ba thứ nằm NGOÀI luồng tiền và có thể hy sinh: notification, analytics, AI. Microservice ở đây không phải mục tiêu — nó là **công cụ để cô lập cái hy sinh được, bảo vệ cái không được hy sinh.** Mọi slide sau chỉ là đi sâu từng nhánh của cây này."*

---

### SLIDE 04 — CORE-TX (toàn vẹn kho)
**Eyebrow:** 03 / INTEGRITY OF STOCK
**Câu hỏi:** *Optimistic hay Pessimistic lock?*
**Sơ đồ:** `Sort UUID → Revalidate giá PG → Reserve @Version` + 3 trạng thái PENDING(15p)/CONFIRMED/CANCELLED.
**Badge góc:** `BigDecimal · @Version · CHECK reserved<=on_hand · ExpiryJob 60s`

**Thoại:** *"Chống oversell có hai cách. Pessimistic lock khóa dòng — chắc, nhưng khi đông người tranh một bản cuối thì xếp hàng chờ nhau, thành nút cổ chai đúng lúc tải cao nhất. Em chọn **optimistic lock**: cho chạy song song, DB tự loại người thua bằng `@Version`, cộng `CHECK (reserved <= on_hand)` làm lưới an toàn tuyệt đối ở tầng DB. Em muốn thất bại HIỂN HIỆN — version conflict báo lại — hơn là nghẽn ngầm. Và sort productId trước khi khóa để triệt deadlock. Đây là chọn đánh đổi, không phải dùng cái mình biết."*

---

### SLIDE 05 — PAYMENT (toàn vẹn tiền)
**Eyebrow:** 04 / INTEGRITY OF MONEY
**Câu hỏi:** *Có được tin trình duyệt người dùng khi chốt đơn?*
**Sơ đồ 2 cột:** returnUrl (browser) ✗ chỉ hiển thị · IPN/QueryDR (server) ✓ verify HMAC + đối chiếu số tiền + chốt đơn.
**Badge:** `HMAC-SHA512 · Single-Attempt · QueryDR claim-commit-trước-khi-gọi-HTTP`

**Thoại:** *"Câu hỏi gốc: có tin client không? returnUrl chạy trên trình duyệt người dùng — mà client thì có thể giả mạo hoặc rớt mạng mất callback. Theo tiên đề, cái gì không đáng tin thì không được động vào toàn vẹn. Nên returnUrl CHỈ hiển thị trạng thái; **chỉ IPN ký HMAC-SHA512 server-to-server, hoặc job đối soát QueryDR, mới được chốt đơn.** Và job đối soát commit trạng thái vào DB TRƯỚC khi gọi HTTP sang VNPay — để không giữ lock khi cổng mạng chậm. Hai lớp: IPN chủ động nhận, QueryDR chủ động hỏi lại."*

---

### SLIDE 06 — RESILIENCE (phần phụ hy sinh êm)
**Eyebrow:** 05 / GRACEFUL DEGRADATION
**Câu hỏi:** *Khi Redis/broker chết thì web làm gì?*
**2 cột:** READ PATH — Redis fail-open (sập → đọc thẳng PostgreSQL, không 500) · WRITE PATH — Outbox (ghi event trong cùng TX order → worker đẩy RabbitMQ/Kafka bằng SKIP LOCKED).

**Thoại:** *"Cache tồn tại để NHANH, không phải để ĐÚNG. Nếu Redis chết mà web trả lỗi 500 thì cache đang làm hệ yếu đi — ngược tiên đề. Nên em chọn **fail-open**: Redis sập thì tự đọc PostgreSQL, chậm hơn nhưng không chết. Còn sự kiện: ghi DB xong mới gọi broker là dual-write — broker chết giữa chừng là mất event, đơn confirmed mà không gửi mail, vỡ toàn vẹn sự kiện. Nên em ghi event vào **outbox trong cùng transaction đơn hàng** — atomic — rồi worker đọc sau bằng `SKIP LOCKED`. Broker tắt tạm cũng không mất gì."*

---

### SLIDE 07 — SPRING-AI (hy sinh có thứ tự)
**Eyebrow:** 06 / AI WITHOUT FRAGILITY
**Câu hỏi:** *AI chậm và hay bịa — làm sao nó không hại hệ thống?*
**Visual:** Timeout ladder ngang `Gemini 10s < AI-service 13s < Core 14s < Frontend 16s` + vòng xoay 9 key + nhánh fallback FILTER.
**Badge:** `Spring AI ChatClient/OpenAiChatModel · reasoning_effort=none (~1-2s) · 429 xoay · 5xx retry · 401 loại · hết key → 503 → FILTER`

**Thoại:** *"AI vi phạm tiên đề ở hai mặt: nó CHẬM (Gemini reasoning 5-14s) và nó BỊA. Em xử từng cái. Chậm: thiết kế **timeout bậc thang** để tầng trong luôn fail TRƯỚC tầng ngoài — AI service tự rơi về fallback trước khi Core kịp timeout, không bao giờ để frontend treo. Bịa: AI chỉ được chọn tối đa 3 UUID từ tập sản phẩm THẬT đã lọc, có hai lớp verify chặn ID lạ — AI tư vấn mà bịa giá là thảm họa. Và nếu cả 9 key hết quota thì xuống chế độ FILTER, người dùng vẫn có kết quả. AI là bonus, đúng tinh thần 'phần phụ hy sinh được'. Em dùng Spring AI ChatClient thật, dựng một client cho mỗi key rồi xoay vòng."*

---

### SLIDE 08 — ADMIN
**Eyebrow:** 07 / COMPLETE BACK OFFICE
**Visual:** 4 ảnh — Dashboard (6 KPI), Inventory (on_hand/reserved/available + restock), Orders (modal chi tiết + timeline), Users (cấp/gỡ merchant + khóa).
**Thoại:** *"Toàn vẹn phải vận hành được, không chỉ đúng trong code. Khu quản trị phân quyền ADMIN/MERCHANT: dashboard nắm doanh thu theo tiền tệ và cảnh báo tồn kho, vòng đời sản phẩm hai chiều, nhập kho có kiểm soát giới hạn ấn bản bằng chính `@Version` ở slide 04, chi tiết đơn kèm timeline và trạng thái VNPay, khóa tài khoản chặn đăng nhập. Cùng một bất biến toàn vẹn, giờ nhìn từ phía người vận hành."*

---

### SLIDE 09 — PROOF
**Eyebrow:** 08 / PROVEN, NOT CLAIMED
**4 số lớn:** `136` Backend test · `14` AI test · `17` Flyway migration · `100%` Modulith verified
> ⚠️ Nói chính xác: **150 test** = 136 backend + 14 AI. 17 migration và Modulith là hạng mục RIÊNG, không gộp vào số test.

**Bullet:**
- Testcontainers Docker THẬT: PostgreSQL 17, Redis, RabbitMQ, Kafka — không mock phần tranh chấp dữ liệu.
- Concurrency test (CyclicBarrier) chứng minh không oversell — đúng slide 04.
- Observability: Actuator + Prometheus + OpenTelemetry/Jaeger.

**Thoại:** *"Tiên đề về toàn vẹn chỉ có giá trị nếu CHỨNG MINH được. 150 test tự động — 136 backend chạy trên Docker thật với Postgres, Redis, RabbitMQ, Kafka; 14 test AI kiểm chính xác từng ca xoay key 429/503/401. Riêng concurrency em dùng CyclicBarrier ép hai transaction tranh một bản cùng lúc, chứng minh không oversell — đúng cái slide bốn nói. Em không demo suông; mọi cơ chế đều có test khóa lại."*

---

### SLIDE 10 — DEMO (có màn KILL SERVICE — đòn mạnh nhất)
**Eyebrow:** 09 / LIVE DEMONSTRATION
**Timeline 5 chặng:**
```
01  STOREFRONT + AI   — tìm kiếm (Redis), tồn kho live, trợ lý AI mode:AI
02  CHECKOUT          — giữ chỗ 15p → VNPay thẻ test → mail bất đồng bộ (Mailpit)
03  RESILIENCE ⚡     — docker stop analytics-service → shop VẪN BÁN
                        docker stop ai-service → trợ lý tự xuống FILTER
04  ADMIN             — dashboard → duyệt đơn → restock → khóa user
05  PROOF             — mở swagger-ui / log 150 test BUILD SUCCESS
```
**Thoại khi tới chặng 03:** *"Giờ em chứng minh tiên đề bằng thao tác thật. Em KILL hẳn analytics-service ngay bây giờ... [gõ `docker stop`] ...và shop vẫn bán được, checkout vẫn chạy. Em kill luôn AI service... trợ lý tự rơi về chế độ lọc, không một lỗi 500 nào. Đây là thứ một monolith một-JVM không làm được: phần phụ chết, toàn vẹn luồng chính không hề hấn."*

> **PHÒNG THỦ:** quay sẵn **video backup mỗi chặng** phòng mạng/VPS trục trặc. Nếu AI 503 thật lúc demo → nói luôn "đây chính là cơ chế fallback em vừa trình bày", biến sự cố thành bằng chứng.

---

### SLIDE 11 — HONESTY (giới hạn = đánh đổi có ý thức)
**Eyebrow:** 10 / HONEST TRADE-OFFS
**2 cột:**
| Giới hạn hiện tại | Vì sao chấp nhận / hướng nâng |
|---|---|
| JWT stateless 15p — user SUSPENDED chờ hết TTL | Đổi lấy tính không-trạng-thái; prod: token_version + Redis blacklist thu hồi tức thì |
| VietQR demo tự xác nhận | **VNPay mới là luồng thật (IPN/QueryDR)**; VietQR là phụ, prod: nối webhook ngân hàng như IPN |
| Nhiều hạ tầng chạy cục bộ | Đổi lấy demo đầy đủ; prod: Kubernetes + Grafana alerting |

**Thoại:** *"Em nhìn thẳng giới hạn — và quan trọng là giải thích vì sao em CHỌN chấp nhận chúng. JWT stateless đánh đổi khả năng thu hồi tức thì lấy tính không-trạng-thái, prod sẽ thêm token_version. VietQR đang demo tự xác nhận, nhưng VNPay mới là luồng thanh toán thật với IPN — VietQR chỉ là phương án phụ. Mỗi giới hạn là một đánh đổi có ý thức, không phải chỗ em bỏ sót."*

---

### SLIDE 12 — CLOSING (quay lại tiên đề)
**Trung tâm:**
> ✳ **R E L I C**
> PRIVATE COLLECTIBLE VAULT
>
> *"Toàn vẹn là bất biến. Phần phụ hy sinh được.
> Mọi dòng code trong hệ này là một câu trả lời cho câu đó."*
>
> Spring Boot 4.1 · Spring Modulith · Spring AI · 150 tests pass

**Thoại:** *"Em xin kết lại bằng đúng câu mở đầu: toàn vẹn là bất biến, phần phụ hy sinh được. Microservice, optimistic lock, IPN, fail-open — không phải sáu tính năng rời rạc, mà sáu hệ quả của một nguyên lý. Em cảm ơn thầy cô, và rất mong câu hỏi phản biện."*

---

## 3. Bộ Q&A Phòng Thủ (quy mọi câu hỏi về tiên đề)

| Giám khảo hỏi | Trả lời (quy về nguyên lý) |
|---|---|
| "Sao không microservice từ đầu?" | "Microservice-first phá ACID khi chưa cần scale. Em giữ toàn vẹn trong Core, chỉ tách cái hy sinh được." |
| "Sao optimistic chứ không pessimistic?" | "Pessimistic chắc nhưng nghẽn khi tranh chấp cao. Toàn vẹn ≠ đánh đổi bằng nghẽn. DB constraint là lưới cuối." |
| "IPN mất thì sao?" | "QueryDR chủ động hỏi lại VNPay định kỳ — không phụ thuộc IPN tới. Hai lớp." |
| "AI để tự do trả lời có hơn không?" | "Chatbot tự do bịa sản phẩm không tồn tại — phá toàn vẹn dữ liệu. Em giới hạn AI chỉ xếp hạng trong catalog thật." |
| "Redis chết thì web chết?" | "Không. Fail-open — đọc thẳng PostgreSQL. Cache là lớp tăng tốc bỏ được, không phải phụ thuộc." |
| "Sao solo mà làm được nhiều vậy?" | "Em không làm bề rộng bằng team 4 người. Em chọn chiều sâu — làm tầng kiến trúc mà team thường né. Mỗi quyết định em giải thích được vì sao, đó là thứ em kiểm soát." |
| "Tách microservice mà dùng chung DB gốc không?" | "Không — notification/analytics có DB riêng (DB-per-service). Giao tiếp qua event, không đọc chéo bảng." |

---

## 4. Checklist ảnh chụp (1440×900, zoom 100%, không dính bookmark)

- [ ] `slide01-hero.png` — `#/home` Hero spotlight
- [ ] `slide07-ai.png` — Trợ lý AI trả kết quả `mode: AI`
- [ ] `slide08-dashboard.png` — `#/admin` 6 KPI + 2 danh sách
- [ ] `slide08-inventory.png` — `#/admin/inventory` on_hand/reserved/available + Nhập thêm
- [ ] `slide08-order-modal.png` — `#/admin/orders` modal chi tiết (Buyer + Timeline + Payment)
- [ ] `slide08-users.png` — `#/admin/users` lọc + Cấp/Gỡ Merchant + Khóa
- [ ] `slide09-tests.png` — terminal `Tests run: 136, Failures: 0` + BUILD SUCCESS
- [ ] (demo) quay video backup chặng 03 resilience: `docker stop` + shop vẫn chạy
