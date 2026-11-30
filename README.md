# Music Box Hà Nội

Nền tảng tra cứu và đặt lịch phòng music box (karaoke mini) tại Hà Nội, dùng AI để chuẩn hóa dữ liệu từ các nguồn công khai.

> **Trạng thái:** đang phát triển. Đã có lược đồ cơ sở dữ liệu, dữ liệu mẫu, khung backend (API Server và Worker), chức năng tài khoản (đăng ký, đăng nhập, phân quyền) tra cứu quán (bản đồ, bộ lọc, trang chi tiết có bảng giá kèm nguồn) và quản trị quán (thêm, sửa, ghim tọa độ, nhập CSV), pipeline AI (hàng đợi tác vụ, Gemini đọc ảnh bảng giá và bài đăng, chuẩn hóa địa chỉ, phát hiện quán trùng, duyệt đề xuất); các chức năng nghiệp vụ khác đang được xây dựng.

## Tính năng

**Người dùng**
- Xem quán trên bản đồ và danh sách, tìm quán gần vị trí hiện tại
- Lọc theo giá mỗi giờ, số người, khung giờ, quán đang mở cửa
- Tìm kiếm bằng câu tự nhiên, ví dụ "phòng cho 6 người dưới 200k ở Cầu Giấy"
- Xem bảng giá theo nhóm ngày, khung giờ, loại phòng; mỗi mức giá kèm nguồn và ngày xác nhận
- Xem lịch trống, đặt phòng, theo dõi và hủy đơn

**Chủ quán**
- Nhận quán bằng giấy tờ xác minh
- Quản lý thông tin, giờ mở cửa, phòng và bảng giá
- Xác nhận hoặc từ chối đơn, ghi khách đến trực tiếp, khóa khung giờ
- Nhận thông báo tức thì qua Web Push hoặc Telegram
- Gửi bài đăng mới; hệ thống tự trích xuất thay đổi để chủ quán xác nhận

**Quản trị viên**
- Nhập nguồn dữ liệu (ảnh bảng giá, bài đăng, danh sách quán)
- Duyệt đề xuất do AI sinh ra, xem cạnh nguồn gốc
- Duyệt yêu cầu nhận quán, theo dõi và chạy lại tác vụ lỗi

## Điểm kỹ thuật chính

- **AI luôn có người duyệt.** Mọi kết quả AI đi qua một đường: nguồn → tác vụ → đề xuất → duyệt → dữ liệu chính thức. Worker kết nối cơ sở dữ liệu bằng một role không có quyền ghi bảng chính thức, nên kể cả khi mã nguồn lỗi, kết quả AI cũng không thể bỏ qua bước duyệt.
- **Chống đặt trùng ở tầng cơ sở dữ liệu.** Đơn đặt lưu khoảng thời gian `tstzrange` với exclusion constraint; hai yêu cầu đặt cùng lúc thì chỉ một đơn thành công.
- **Hàng đợi tác vụ trong PostgreSQL.** Dùng `FOR UPDATE SKIP LOCKED` và `LISTEN/NOTIFY`, không cần message broker riêng.
- **Tìm kiếm địa lý.** PostGIS cho tìm quán gần, `pg_trgm` và `unaccent` cho tìm theo tên không dấu. Giờ mở cửa qua đêm, mở 24 giờ và khung giá vắt qua nửa đêm được xử lý bằng hàm SQL (`venue_open_at`, `venue_open_during`, `price_rule_overlaps`).

## Công nghệ

| Thành phần | Công nghệ |
|---|---|
| Frontend | Next.js 16, TypeScript, Tailwind CSS, PWA, Leaflet + OpenStreetMap |
| Backend | Spring Boot 4, Java 21, Spring AI (Gemini) |
| Cơ sở dữ liệu | PostgreSQL 16, PostGIS, Flyway |
| Lưu tệp | Kho tương thích S3 (SeaweedFS khi phát triển) |
| Thông báo | Web Push (VAPID), Telegram Bot API, SMTP |
| Triển khai | Docker Compose, Nginx |

## Kiến trúc

```
Trình duyệt ── Nginx ──┬── Frontend (Next.js)
                       └── API Server (Spring Boot, profile api)
                                 │
                    PostgreSQL + PostGIS ── Kho S3
                                 │
                       Worker (Spring Boot, profile worker)
                                 │
              Gemini · Geocoding · Apify / Graph API · Web Push · Telegram
```

Backend là một mã nguồn chạy hai tiến trình:
- **API Server** (`api`): toàn bộ nghiệp vụ, tạo tác vụ khi có nguồn dữ liệu mới, là nơi duy nhất ghi dữ liệu chính thức.
- **Worker** (`worker`): lấy tác vụ từ hàng đợi, gọi AI và dịch vụ ngoài, ghi kết quả thành đề xuất chờ duyệt, gửi thông báo, chạy tác vụ định kỳ.

## Cấu trúc thư mục

```
.
├── backend/                     Spring Boot
│   └── src/main/
│       ├── java/vn/musicbox/    mã nguồn theo module
│       └── resources/db/migration/   migration Flyway
├── frontend/                    Next.js
├── database/
│   ├── seed/                    dữ liệu mẫu, chỉ dùng khi phát triển
│   ├── scripts/                 sao lưu, khôi phục
│   └── diagrams/                sơ đồ quan hệ
├── deploy/
│   ├── db/                      tạo role cơ sở dữ liệu
│   ├── s3/                      cấu hình kho S3 khi phát triển
│   └── nginx/
└── docker-compose.yml
```

### Module backend (`vn.musicbox`)

| Module | Phụ trách |
|---|---|
| `identity` | đăng ký, đăng nhập, JWT, hồ sơ |
| `venue` | quán, chuỗi, giờ mở cửa, loại phòng, sự kiện |
| `pricing` | bảng giá, tính giá đơn |
| `search` | lọc, tìm quán gần, tìm bằng câu tự nhiên |
| `owner` | nhận quán, cổng chủ quán |
| `ingestion` | nguồn dữ liệu, tải tệp, thu thập fanpage |
| `review` | đề xuất, duyệt, chủ quán xác nhận thay đổi |
| `booking` | phòng, lịch trống, đơn đặt |
| `notification` | thông báo trong ứng dụng, Web Push, Telegram, email |
| `job` | hàng đợi tác vụ, worker, tác vụ định kỳ |
| `llm` | prompt, kiểu kết quả, gọi mô hình ngôn ngữ |
| `shared` | cấu hình, xử lý lỗi, lưu tệp, nhật ký thao tác |

Quy ước:
- Module chỉ gọi lớp `service` của module khác.
- `llm` chỉ được gọi từ `search` và từ các handler tác vụ của worker.
- Lược đồ chỉ thay đổi bằng migration Flyway mới (`V2__...`), không sửa migration đã chạy.

## Chạy trên máy

Docker chỉ chạy hạ tầng (cơ sở dữ liệu, kho S3, Adminer); backend và frontend chạy trực tiếp trên máy để tự nạp lại khi sửa mã.

Yêu cầu: Docker Desktop, JDK 21, Node.js 22.

**1. Hạ tầng**

```bash
cp .env.example .env
docker compose up -d
```

**2. Backend** (mỗi lệnh một cửa sổ terminal, chạy trong thư mục `backend`)

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=api,dev      # API Server
./mvnw spring-boot:run -Dspring-boot.run.profiles=worker,dev   # Worker
```

Lần chạy đầu, API Server dùng Flyway tạo lược đồ; profile `dev` nạp thêm dữ liệu mẫu ở `database/seed`.
Khởi động API Server trước Worker. Worker cần `GEMINI_API_KEY` trong `.env` (lấy ở Google AI Studio) để đọc ảnh và bài đăng; thiếu khóa thì tác vụ AI báo lỗi ở trang Tác vụ, các phần khác vẫn chạy. Model mặc định `gemini-3.6-flash`, đổi bằng `GEMINI_MODEL`.
Trên Windows dùng `mvnw.cmd` nếu chạy bằng PowerShell hoặc CMD.

**3. Frontend** (thư mục `frontend`)

```bash
npm install
npm run dev
```

| Tiến trình | Địa chỉ |
|---|---|
| Frontend | http://localhost:3000 (chuyển tiếp `/api/*` sang API Server) |
| API Server | http://localhost:8080, kiểm tra nhanh: http://localhost:8080/api/health |
| Worker | không mở cổng HTTP |
| PostgreSQL | `localhost:5433` (user `musicbox`, mật khẩu `musicbox_dev`) |
| Adminer | http://localhost:8081 |
| S3 API | http://localhost:8333 |

Tài khoản mẫu (mật khẩu `matkhau123`): `admin@example.com`, `chuquan@example.com`, `khach@example.com`.

**Thử pipeline AI:** đăng nhập `admin@example.com`, vào **Quản trị → Nguồn**, chọn quán, tải lên một ảnh bảng giá. Vài giây sau (khoảng 8–10 giây với Gemini Flash) nguồn hiện "Có thông tin mới" kèm nút **Duyệt**. Trang duyệt đặt ảnh gốc cạnh bảng giá đề xuất, tô màu khung giá mới hoặc đổi giá; sửa được trước khi duyệt. Duyệt xong, trang quán hiện giá mới kèm nguồn và ngày đăng. Trang **Tác vụ** liệt kê tác vụ lỗi và cho chạy lại.

Khi `JWT_SECRET` để trống, profile `dev` tự sinh khóa ký ngẫu nhiên: mỗi lần khởi động lại API Server, người dùng phải đăng nhập lại. Để giữ phiên, đặt một khóa cố định trong `.env`:

```bash
openssl rand -base64 32    # dán kết quả vào JWT_SECRET
```

Dựng lại cơ sở dữ liệu từ đầu (xóa toàn bộ dữ liệu), rồi chạy lại API Server để Flyway tạo lược đồ:

```bash
docker compose down -v && docker compose up -d
```

### Kiểm thử

```bash
cd backend && ./mvnw test        # cần Docker: Testcontainers dựng PostgreSQL + PostGIS
cd frontend && npm run lint && npm run build
```

Chi tiết cơ sở dữ liệu, phân quyền và truy vấn mẫu: [database/README.md](database/README.md).

## Bảo mật

- Không commit `.env`; mọi khóa API và mật khẩu khai báo qua biến môi trường (xem `.env.example`).
- Mật khẩu và khóa trong `docker-compose.yml`, `deploy/s3/s3.json` chỉ dùng cho máy phát triển; các cổng chỉ mở trên `127.0.0.1`.
- Mật khẩu băm bằng bcrypt. Access token JWT (HS256) sống 15 phút, chỉ giữ trong bộ nhớ trình duyệt; refresh token nằm trong cookie `HttpOnly`, `SameSite=Strict`, giới hạn đường dẫn `/api/auth`, và chỉ lưu mã băm SHA-256 trong cơ sở dữ liệu.
- Refresh token xoay vòng mỗi lần làm mới; dùng lại token đã thu hồi bị coi là bị đánh cắp và mọi phiên của tài khoản đó bị thu hồi. Đổi mật khẩu đăng xuất mọi thiết bị khác.
- Ngoài môi trường `dev`, API Server từ chối khởi động nếu thiếu `JWT_SECRET`.
- Dữ liệu seed khảo sát chỉ dùng để phát triển và kiểm thử.
