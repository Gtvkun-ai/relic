# BÁO CÁO ĐỒ ÁN CUỐI KỲ — RELIC

**Hệ thống thương mại điện tử vật phẩm sưu tầm phiên bản giới hạn**

| Thông tin | Nội dung |
|---|---|
| Học phần | [Bổ sung tên học phần] |
| Giảng viên hướng dẫn | [Bổ sung họ tên] |
| Nhóm thực hiện | [Bổ sung mã nhóm] |
| Thành viên | [Bổ sung họ tên và mã sinh viên] |
| Ngày cập nhật | 29/11/2026 |

> Trước khi nộp, nhóm cần điền thông tin học phần, giảng viên, thành viên, ảnh chụp giao diện và địa chỉ triển khai ổn định.

## Tóm tắt

RELIC là nền tảng bán vật phẩm sưu tầm có số lượng phát hành giới hạn. Hệ thống hỗ trợ khách tham quan danh mục, xem số lượng còn lại, tạo giỏ hàng, đặt hàng, thanh toán VNPay và theo dõi đơn hàng. Người dùng có thể đăng nhập bằng tài khoản RELIC hoặc tài khoản Google; các quyền CUSTOMER, MERCHANT và ADMIN được kiểm tra ở backend.

Frontend React/TypeScript và backend Spring Boot được tổ chức thành hai dự án riêng. Backend dùng PostgreSQL, Spring Data JPA và Flyway; các nghiệp vụ đặt hàng, tồn kho, thanh toán và thông báo được tách thành các module có ranh giới rõ. Bản chạy cơ bản là modular monolith. Các cấu hình mở rộng bổ sung notification, analytics và AI thành dịch vụ riêng khi cần trình diễn microservice.

RELIC tích hợp VNPay Sandbox, Spring Email, trợ lý gợi ý vật phẩm dùng Spring AI, báo cáo PDF, Redis, RabbitMQ, Kafka, GraphQL và giám sát Prometheus/Grafana. Các dịch vụ bên ngoài được bật bằng biến môi trường. Mã nguồn không chứa OAuth Client ID, thông tin merchant VNPay, SMTP credential hay API key thật.

**Từ khóa:** thương mại điện tử, Spring Boot, Spring Data JPA, PostgreSQL, VNPay, RBAC, Google Identity Services, Spring Email, microservice, Spring AI.

## 1. Giới thiệu

### 1.1. Bối cảnh

Thị trường đồ sưu tầm thường phát hành từng phiên bản với số lượng xác định. Người mua cần biết vật phẩm còn khả dụng, lịch mở bán và trạng thái đơn hàng; đơn vị bán cần quản lý tồn kho, phân quyền nhân viên và xác nhận giao dịch. RELIC mô hình hóa các nhu cầu đó trong một website tiếng Việt có giao diện hướng đến trải nghiệm lưu trữ và sưu tầm.

### 1.2. Mục tiêu

- Xây dựng frontend và backend độc lập, giao tiếp qua REST API.
- Cung cấp đăng ký, đăng nhập, đăng nhập Google và phân quyền ba nhóm người dùng.
- Quản lý danh mục, bộ sưu tập, phiên mở bán, giỏ hàng, tồn kho và đơn hàng.
- Tích hợp VNPay Sandbox để tạo giao dịch và xác minh kết quả thanh toán.
- Gửi email thông báo nghiệp vụ bằng Spring Mail.
- Tổ chức source theo module để có thể chạy monolith hoặc mở rộng một số module thành dịch vụ riêng.
- Cung cấp hướng dẫn chạy local, triển khai container và tài liệu báo cáo.

### 1.3. Phạm vi

Đồ án tập trung vào luồng bán hàng vật phẩm giới hạn: xem hàng, đăng ký/đăng nhập, giữ tồn kho khi checkout, thanh toán, nhận kết quả xác minh và xem lịch sử đơn. Hệ thống có các trang quản trị sản phẩm, tồn kho, người dùng, drop, thanh toán và báo cáo.

Đăng nhập Google dùng Google Identity Services và ID token. Yêu cầu “Gmail hoặc Facebook” được đáp ứng bằng đăng nhập Google; Facebook Login chưa nằm trong phạm vi hiện tại. Đăng nhập Google trên môi trường thật cần Client ID thuộc project Google Cloud của nhóm.

## 2. Yêu cầu và vai trò người dùng

### 2.1. Vai trò

| Vai trò | Quyền chính |
|---|---|
| CUSTOMER | Xem sản phẩm, quản lý giỏ hàng, đặt hàng, thanh toán, xem thông báo và chứng nhận sưu tầm của mình. |
| MERCHANT | Quản lý catalog, tồn kho, drop và xử lý đơn hàng theo quyền được cấp. |
| ADMIN | Quản trị người dùng và vai trò, xem báo cáo, đối soát thanh toán và sử dụng chức năng quản trị. |

Tài khoản đăng ký mới nhận CUSTOMER. Chỉ ADMIN có API cấp vai trò MERCHANT. Backend kiểm tra quyền bằng Spring Security và method authorization; ẩn/hiện nút trên frontend chỉ là hỗ trợ điều hướng, không thay thế kiểm tra quyền máy chủ.

### 2.2. Đối chiếu yêu cầu đồ án

| Yêu cầu | Hiện thực trong RELIC |
|---|---|
| Đăng nhập Gmail hoặc Facebook | Google Sign-In qua Google Identity Services; có thể liên kết Google với tài khoản RELIC. |
| Ít nhất ba nhóm người dùng | CUSTOMER, MERCHANT, ADMIN; có endpoint quản trị cấp vai trò Merchant. |
| Thanh toán online | VNPay Sandbox, ký HMAC-SHA512, IPN, return URL và đối soát giao dịch. |
| Spring Data JPA | Entity và repository JPA cho catalog, inventory, identity, cart, order, payment, drop và certificate; Flyway quản lý schema. |
| Spring Email | Spring Mail/JavaMailSender gửi email từ notification intent; Mailpit dùng để nhận email giả lập khi chạy local. |
| Frontend và backend riêng | `frontend/` là project React/TypeScript/Vite; `backend/` là project Spring Boot/Maven. Frontend chỉ gọi REST API, không truy cập database và không chứa secret server. |
| Khoảng 10 màn hình | Frontend có hơn 20 trạng thái/trang theo route, liệt kê ở mục 6. |
| Báo cáo đầy đủ | Báo cáo này mô tả yêu cầu, kiến trúc, dữ liệu, luồng nghiệp vụ, triển khai và giới hạn cấu hình. |
| Source code tổ chức tốt | Backend chia module theo nghiệp vụ, có API/application/domain/infrastructure; có tài liệu kiến trúc và ADR. |
| Điểm cộng | Có cấu hình microservice, AI, Kafka/RabbitMQ/Redis/GraphQL/JasperReports và container deployment. |

## 3. Công nghệ sử dụng

| Thành phần | Công nghệ | Vai trò |
|---|---|---|
| Frontend | React, TypeScript, Vite | Giao diện cửa hàng và khu vực quản trị. |
| Backend | Java 21, Spring Boot | REST API, nghiệp vụ, bảo mật và tích hợp. |
| Bảo mật | Spring Security, JWT, Google Identity Services | Xác thực, token nội bộ và phân quyền. |
| Cơ sở dữ liệu | PostgreSQL | Lưu dữ liệu nghiệp vụ chính. |
| ORM và migration | Spring Data JPA, Hibernate, Flyway | Mapping entity/repository và thay đổi schema có phiên bản. |
| Thanh toán | VNPay Sandbox | Tạo URL thanh toán, xác thực callback và đối soát. |
| Email | Spring Mail, JavaMailSender, Mailpit | Gửi và xem email trong môi trường demo. |
| Cache | Redis | Cache đường đọc catalog; PostgreSQL vẫn là nguồn dữ liệu chính. |
| Messaging | RabbitMQ, Kafka | Phát notification event và xử lý analytics. |
| Tích hợp AI | Spring AI, OpenAI-compatible model | Xếp hạng vật phẩm từ danh sách ứng viên catalog. |
| API quản trị | REST, GraphQL | REST cho luồng nghiệp vụ; GraphQL cho truy vấn catalog quản trị. |
| Báo cáo | JasperReports | Xuất PDF doanh thu, hiệu suất drop và chứng nhận. |
| Vận hành | Docker Compose, Actuator, Prometheus, Grafana, OpenTelemetry | Chạy dịch vụ, health check, metrics và tracing. |

Phiên bản framework và dependency có thể xem trong các file Maven/Node của repository. Hệ thống được đóng gói bằng container để chạy local hoặc chuyển sang máy chủ cloud có hỗ trợ Docker.

## 4. Kiến trúc hệ thống

### 4.1. Sơ đồ tổng quan

~~~mermaid
flowchart LR
  Browser[Trình duyệt] --> FE[Frontend React / Vite]
  FE --> API[Backend Spring Boot REST]
  API --> DB[(PostgreSQL)]
  API --> Cache[(Redis)]
  API --> MQ[RabbitMQ]
  API --> Kafka[Kafka]
  API --> VNPay[VNPay Sandbox]
  API --> Mail[SMTP / Mailpit]
  API --> AI[AI service Spring AI]
  API --> Reports[JasperReports PDF]
  Prom[Prometheus] --> API
  Grafana[Grafana] --> Prom
~~~

### 4.2. Modular monolith và mở rộng dịch vụ

Mặc định, các module nghiệp vụ chạy trong một backend và dùng chung PostgreSQL. Ranh giới module được kiểm soát bằng Spring Modulith:

- **identity:** tài khoản, Google identity, JWT, vai trò và ngữ cảnh người dùng.
- **catalog:** sản phẩm, bộ sưu tập, tìm kiếm, drop, chứng nhận và trợ lý catalog.
- **inventory:** số lượng phát hành, tồn kho và giữ hàng có optimistic locking.
- **cart:** giỏ hàng thuộc về tài khoản đã đăng nhập.
- **ordering:** checkout, snapshot giá và vòng đời đơn hàng.
- **payment:** giao dịch VNPay, callback, IPN và đối soát.
- **notification:** thông báo và gửi email theo intent/outbox.
- **analytics:** lượt xem, xu hướng và dữ liệu tổng hợp.
- **reporting:** truy vấn và xuất báo cáo PDF.

Khi chạy chế độ distributed, notification, analytics và AI có thể chạy thành service riêng qua cấu hình trong infra. Đây là lựa chọn mở rộng; luồng giao dịch cốt lõi vẫn nằm trong backend monolith để giữ tính nhất quán của checkout và tồn kho.

### 4.3. Cấu trúc source

~~~text
frontend/                 React + TypeScript + Vite
backend/                  Spring Boot monolith
services/worker/          Notification và analytics worker
services/ai/              Dịch vụ xếp hạng vật phẩm bằng AI
infra/                    Docker Compose, biến mẫu, monitoring
docs/                     Kiến trúc, API, ADR và báo cáo
~~~

`frontend/` và `backend/` là hai project có dependency, lệnh build và điểm chạy riêng. Frontend được quản lý bằng `frontend/package.json`, Vite và TypeScript; backend được quản lý bằng `backend/pom.xml`, Maven Wrapper và Java 21. Trình duyệt gọi các endpoint `/api/v1/...` qua REST API tại địa chỉ cấu hình bởi `VITE_API_BASE_URL`; frontend không mở kết nối tới PostgreSQL và không nhận thông tin đăng nhập database, JWT secret, VNPay hash secret, SMTP password hay API key. Các credential và tích hợp thanh toán/email do backend quản lý từ biến môi trường. Docker Compose cũng build frontend và backend bằng hai build context riêng. Hướng dẫn chạy từng phần trong ba terminal PowerShell được ghi ở `QUICKSTART.md`; bước backend nạp `infra/.env` vào process hiện tại rồi ánh xạ các cổng Docker sang `localhost`.

## 5. Thiết kế dữ liệu và nghiệp vụ

### 5.1. Nhóm dữ liệu

| Nhóm | Entity/bảng tiêu biểu | Mục đích |
|---|---|---|
| Catalog | Product, ProductCollection | Mô tả sản phẩm, giá, bộ sưu tập và phiên bản giới hạn. |
| Inventory | InventoryItem | Tổng số lượng, số lượng giữ và phiên bản optimistic lock. |
| Identity | UserAccount, GoogleIdentity, user_account_roles | Hồ sơ tài khoản, liên kết Google và danh sách vai trò. |
| Cart | Cart, CartItem | Giỏ thuộc tài khoản, số lượng và snapshot hiển thị. |
| Ordering | Order, OrderItem | Đơn hàng và snapshot giá/tên tại thời điểm checkout. |
| Payment | VnpayPayment | Tham chiếu giao dịch, số tiền, trạng thái và dữ liệu đối soát. |
| Limited edition | DropItem, CertificateItem | Lịch mở bán và chứng nhận vật phẩm đã mua. |
| Notification | notification_intents, notification_outbox | Theo dõi thông báo cần gửi và trạng thái xử lý. |
| Analytics | analytics outbox/event tables | Ghi nhận sự kiện và tổng hợp xu hướng. |

PostgreSQL lưu dữ liệu nghiệp vụ. Các repository kế thừa Spring Data JPA; Flyway migrations là nguồn quản lý schema, Hibernate được cấu hình validate. Một số bảng hạ tầng như outbox/registry dùng JDBC phù hợp với giao dịch tích hợp module.

### 5.2. Đăng ký và đăng nhập

1. Người dùng đăng ký bằng email/mật khẩu hoặc chọn Google Sign-In.
2. Với Google, frontend gửi ID token đến backend; backend xác minh chữ ký, issuer, audience, thời hạn và email đã xác minh.
3. Backend liên kết tài khoản bằng Google subject ổn định; không tự ghép tài khoản chỉ vì trùng email.
4. Backend phát RELIC JWT ngắn hạn. Frontend giữ token trong session storage theo tab và gửi Bearer token cho API.
5. API kiểm tra vai trò trước khi cho phép thao tác quản trị.

### 5.3. Checkout và tồn kho

1. CUSTOMER thêm vật phẩm vào giỏ.
2. Khi checkout, backend tải lại giá hiện tại từ Catalog, xác nhận số lượng và tạo snapshot cho đơn.
3. Inventory giữ số lượng trong thời gian giới hạn bằng transaction và optimistic locking.
4. Nếu bước nào thất bại, giao dịch checkout được rollback; giỏ hàng không thể đặt thay cho tài khoản khác.
5. Đơn ở trạng thái chờ thanh toán/xác nhận cho đến khi nghiệp vụ phù hợp được hoàn tất; đơn hủy sẽ giải phóng hàng giữ.

### 5.4. Thanh toán VNPay

1. Backend tạo giao dịch, mã tham chiếu và URL VNPay có chữ ký HMAC-SHA512.
2. Người dùng thanh toán trên VNPay Sandbox rồi được chuyển về return URL.
3. Return URL chỉ phục vụ giao diện; backend không tin trạng thái do trình duyệt gửi.
4. IPN hợp lệ hoặc đối soát QueryDR được xác minh chữ ký, số tiền và mã tham chiếu trước khi chốt trạng thái.
5. Xử lý idempotent để callback lặp không ghi nhận giao dịch nhiều lần.

Muốn thanh toán thật cần merchant code, hash secret và callback URL có thể truy cập từ VNPay. Các giá trị đó được cấu hình trên server, không đưa vào frontend hoặc Git.

### 5.5. Email và AI

Email được tạo từ notification intent sau sự kiện đơn hàng. Worker dùng JavaMailSender để gửi SMTP; Mailpit thay SMTP thật khi demo local để nhóm kiểm tra nội dung trong hộp thư web.

Collector Assistant gửi sở thích cùng danh sách ứng viên catalog tới AI service riêng. AI chỉ trả ID của tối đa ba sản phẩm để xếp hạng; không có quyền ghi dữ liệu nghiệp vụ. API key và service token phải cấu hình ở backend/AI service. AI tắt mặc định nếu chưa có key.

## 6. Giao diện

### Đối chiếu yêu cầu 7: tối thiểu 10 màn hình

Frontend dùng hash route trong `frontend/src/App.tsx`. Có 25 mẫu route: 6 route cửa hàng, 10 route khách hàng, 6 route dành cho Merchant/Admin và 3 route chỉ dành cho Admin. Các route có tham số như sản phẩm, bộ sưu tập và đơn hàng đại diện cho nhiều màn hình nội dung khác nhau.

| Khu vực | Route | Truy cập |
|---|---|---|
| Cửa hàng | `#/home`, `#/catalog`, `#/product/{slug}`, `#/collections`, `#/collection/{slug}`, `#/drops` | Công khai |
| Khách hàng | `#/login`, `#/register`, `#/account`, `#/cart`, `#/checkout`, `#/payment`, `#/orders`, `#/order/{id}`, `#/notices`, `#/certificates` | Đăng nhập để xem dữ liệu cá nhân/đơn hàng; thông báo và chứng nhận yêu cầu vai trò `CUSTOMER` |
| Merchant/Admin | `#/admin/products`, `#/admin/inventory`, `#/admin/orders`, `#/admin/drops`, `#/admin/analytics`, `#/admin/catalog-dashboard` | Vai trò `MERCHANT` hoặc `ADMIN` |
| Admin | `#/admin/users`, `#/admin/payments`, `#/admin/reports` | Vai trò `ADMIN` |

Thiết kế dùng tông màu trung tính, tiêu đề serif và khoảng trắng rộng theo chủ đề lưu trữ vật phẩm. `frontend/src/App.css` có breakpoint 1060 px và 680 px; ở màn hình nhỏ, phần hero và trang chi tiết chuyển thành một cột, lưới sản phẩm thu về một cột. Các trạng thái rỗng và yêu cầu đăng nhập được trình bày ngay trong từng trang.

### Ảnh minh chứng

Đã chụp 16 màn hình desktop ở kích thước 1536 × 816 px và hai ảnh mobile (Home, Catalog) ở viewport giả lập 400 × 648 px. Bộ ảnh gồm Home, Catalog, chi tiết sản phẩm, bộ sưu tập, Limited Drops, Login, Register, Account, Cart, Checkout, Payment, Orders và các trang quản trị. Ảnh được chụp trong phiên khách chưa đăng nhập nên không chứa email hoặc token cá nhân. Vì vậy, ảnh quản trị thể hiện trạng thái chặn quyền; muốn minh họa dữ liệu quản trị sau đăng nhập cần chụp bổ sung bằng tài khoản demo phù hợp.

Lưu ý: bộ ảnh hiện có được chụp trước lần làm mới giao diện V22; ảnh vẫn minh họa route và trạng thái truy cập, nhưng cần chụp lại trước khi nộp nếu muốn ảnh khớp hoàn toàn với màu sắc và thẻ sản phẩm mới.

Danh mục ảnh, route, quyền truy cập và ghi chú trạng thái được liệt kê tại [`docs/ui-evidence/README.md`](ui-evidence/README.md).

## 7. Bảo mật và cấu hình môi trường

- JWT ký HS256; secret phải dài tối thiểu theo cấu hình backend và không được dùng giá trị demo ở production.
- Password được băm bằng PasswordEncoder của Spring Security.
- Google ID token được xác minh phía server; frontend chỉ chứa Client ID công khai.
- Quyền được kiểm tra ở SecurityFilterChain và method security.
- Callback VNPay được xác thực bằng chữ ký và đối chiếu thông tin giao dịch.
- Service token cho AI/worker phải riêng biệt, đủ entropy và chỉ dùng trong mạng nội bộ.
- Redis chỉ là cache; không dùng Redis làm nguồn dữ liệu cho thanh toán hoặc tồn kho.
- Môi trường production cần HTTPS, secrets manager hoặc biến môi trường bảo vệ, database backup và giới hạn cổng quản trị.

Các cấu hình cần có để bật tích hợp thật:

| Tích hợp | Biến/cấu hình | Môi trường demo |
|---|---|---|
| Google Sign-In | GOOGLE_CLIENT_ID | Lấy từ Google Cloud Console; khai báo origin frontend. |
| VNPay | VNPAY_TMN_CODE, VNPAY_HASH_SECRET, VNPAY_RETURN_URL | Dùng merchant sandbox và tunnel HTTPS nếu chạy local. |
| SMTP thật | SMTP_HOST, SMTP_PORT, SMTP_USERNAME, SMTP_PASSWORD, RELIC_MAIL_ENABLED | Local dùng Mailpit, không gửi ra Internet. |
| AI | OPENAI_API_KEY, RELIC_AI_TOKEN, RELIC_AI_ENABLED | Tắt mặc định; bật service AI riêng khi đã cấu hình. |
| JWT | RELIC_JWT_SECRET | Thay giá trị dev bằng secret ngẫu nhiên trước khi triển khai. |

## 8. Chạy và triển khai

### 8.1. Chạy local bằng Docker Compose

Yêu cầu: Docker Desktop/Engine, Java 21 trở lên, Node.js 20 trở lên và npm.

~~~powershell
cd infra
Copy-Item .env.example .env
docker compose --profile app --profile mail up -d --build
~~~

Sau khi các container sẵn sàng:

- Frontend: http://localhost:5173
- Backend health: http://localhost:8080/api/v1/health
- RabbitMQ management: http://localhost:15672
- Mailpit: http://localhost:8025

File QUICKSTART.md trong repository có thêm cách chạy frontend/backend riêng, bật analytics, Kafka, microservice và monitoring. Tài khoản bootstrap admin chỉ dành cho demo local; phải thay credential trước khi đưa lên Internet.

### 8.2. Triển khai Internet/Cloud

Các image và Docker Compose có thể chạy trên VM hoặc nền tảng cloud hỗ trợ container. Khi triển khai:

1. Dùng PostgreSQL có persistent storage và backup.
2. Cấu hình HTTPS/domain cho frontend và các callback Google/VNPay.
3. Chỉ public frontend/API gateway; không public PostgreSQL, Redis, Kafka, RabbitMQ hay cổng quản trị metrics.
4. Nạp secret qua cấu hình bảo mật của nền tảng; không commit file .env thật.
5. Bật health check và log/metrics; kiểm tra callback VNPay từ Internet.
6. Dùng workflow release/staging trong GitHub Actions nếu runner và secrets đã được cấu hình.

Địa chỉ trycloudflare dùng để demo nhanh có thể thay đổi hoặc hết hiệu lực. Khi nộp, nhóm nên thay bằng domain/tunnel ổn định và cập nhật Google authorized origin cùng VNPay callback.

## 9. Kiểm thử và đánh giá

Repository có unit test, kiểm tra hợp đồng/controller, kiểm thử tích hợp PostgreSQL/Redis/RabbitMQ/Kafka qua Testcontainers và kiểm tra ranh giới module. Frontend có kiểm tra session/typecheck/build; infra có acceptance checks. Các kiểm tra này được tổ chức theo nghiệp vụ để phát hiện lỗi về quyền, tồn kho, thanh toán và sự kiện.

Trước khi nộp, nhóm cần chạy bộ lệnh trong QUICKSTART.md trên máy có Docker và ghi lại kết quả thực tế, đặc biệt là backend test suite, frontend typecheck/build, luồng Google với Client ID thật và giao dịch VNPay Sandbox. Báo cáo chỉ nên ghi “đạt” sau khi nhóm lưu được kết quả chạy và ảnh minh chứng.

| Hạng mục nghiệm thu | Minh chứng cần lưu |
|---|---|
| Đăng nhập và vai trò | Ảnh đăng nhập Google, tài khoản CUSTOMER/MERCHANT/ADMIN và API bị từ chối khi sai quyền. |
| JPA và dữ liệu | Migration thành công, danh mục/đơn hàng được đọc ghi trên PostgreSQL. |
| Email | Email thử nghiệm hiển thị trong Mailpit hoặc hộp thư SMTP cấu hình. |
| VNPay | URL giao dịch sandbox, IPN/đối soát hợp lệ và trạng thái đơn sau callback. |
| Giao diện | Ảnh các trang chính trên desktop và mobile. |
| AI/microservice | Log health check và một yêu cầu xếp hạng thành công khi dịch vụ được bật. |
| Cloud | URL hoạt động, health endpoint và cấu hình domain/callback đã khớp. |

## 10. Kết quả, giới hạn và hướng phát triển

RELIC có luồng cửa hàng giới hạn từ catalog đến order, tồn kho, VNPay và email; phân quyền ba nhóm được áp dụng ở backend. Kiến trúc modular monolith giúp demo đơn giản và giữ consistency, trong khi các compose overlay cho phép trình diễn notification, analytics và AI chạy riêng.

Các dịch vụ Google, VNPay, SMTP thật và AI phụ thuộc credential do nhóm đăng ký. Mã nguồn không thể kích hoạt các tích hợp này nếu thiếu cấu hình nhà cung cấp. Facebook Login chưa được cài vì yêu cầu cho phép chọn Google hoặc Facebook và Google Sign-In đã được chọn.

Hướng phát triển tiếp theo:

- Bổ sung refresh-token rotation và chính sách thu hồi phiên.
- Hoàn thiện quy trình hoàn tiền và xử lý khi VNPay timeout kéo dài.
- Cải thiện nội dung email song ngữ, giao diện quản trị và báo cáo theo nhu cầu giảng viên.
- Bổ sung logging/audit cho thao tác quản trị và chính sách lưu trữ dữ liệu.
- Chỉ tách thêm microservice khi có nhu cầu tải/đội ngũ vận hành rõ ràng.

## Kết luận

RELIC đáp ứng các yêu cầu cốt lõi của đồ án: đăng nhập Google, ba vai trò, thanh toán VNPay, Spring Data JPA, Spring Email, frontend/backend tách riêng, nhiều hơn mười màn hình và source có cấu trúc module. Các điểm cộng gồm cấu hình microservice hợp lý, AI, công nghệ phù hợp seminar và khả năng đóng gói triển khai cloud.

Để bản demo hoàn chỉnh khi bảo vệ, nhóm cần nạp credential Google/VNPay/SMTP/AI phù hợp, chạy quy trình nghiệm thu và thay URL tunnel tạm thời bằng địa chỉ có thể truy cập trong buổi trình bày.

## Tài liệu tham khảo

1. Spring Boot Reference Documentation — https://docs.spring.io/spring-boot/
2. Spring Data JPA — https://spring.io/projects/spring-data-jpa
3. Spring Security — https://spring.io/projects/spring-security
4. React Documentation — https://react.dev/
5. PostgreSQL Documentation — https://www.postgresql.org/docs/
6. Google Identity Services — https://developers.google.com/identity/gsi/web
7. Tài liệu tích hợp VNPay Sandbox do đơn vị cung cấp merchant account phát hành.
8. Tài liệu nội bộ RELIC: QUICKSTART.md, docs/architecture.md, docs/module-map.md, docs/google-login.md và các ADR trong docs/adr/.
