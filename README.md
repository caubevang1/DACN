# Music Box Hà Nội

Nền tảng tra cứu và đặt lịch phòng music box (karaoke mini) tại Hà Nội, dùng AI để chuẩn hóa dữ liệu từ các nguồn công khai.

> **Trạng thái:** đang phát triển. Đã có lược đồ cơ sở dữ liệu, dữ liệu mẫu, khung backend (API Server và Worker), chức năng tài khoản (đăng ký, đăng nhập, phân quyền) tra cứu quán (bản đồ, bộ lọc, trang chi tiết có bảng giá kèm nguồn) và quản trị quán (thêm, sửa, ghim tọa độ, nhập CSV), pipeline AI (hàng đợi tác vụ, Gemini đọc ảnh bảng giá và bài đăng, chuẩn hóa địa chỉ, phát hiện quán trùng, duyệt đề xuất), chủ quán (nhận quán, cổng chủ quán, gửi bài mới và xác nhận từng thay đổi, yêu cầu gỡ thông tin, thông báo trong ứng dụng và email, PWA nhận chia sẻ trên Android), đặt phòng (lưới phòng × giờ, chống đặt trùng, chủ quán xác nhận đơn) và thông báo qua Web Push, Telegram, email.

## Tính năng

**Người dùng**
- Xem quán trên bản đồ và danh sách, tìm quán gần vị trí hiện tại
- Lọc theo giá mỗi giờ, số người, khung giờ, quán đang mở cửa
- Tìm kiếm bằng câu tự nhiên ngay trong ô tìm quán, ví dụ "6 người dưới 200k ở Cầu Giấy tối nay"; hệ thống ghi rõ đã hiểu những gì và cho bỏ từng điều kiện
- Xem bảng giá theo nhóm ngày, khung giờ, loại phòng; mỗi mức giá kèm nguồn và ngày xác nhận
- Xem lịch trống, đặt phòng, theo dõi và hủy đơn

**Chủ quán**
- Nhận quán bằng giấy tờ xác minh
- Quản lý thông tin, giờ mở cửa, phòng và bảng giá
- Xác nhận hoặc từ chối đơn, ghi khách đến trực tiếp, khóa khung giờ
- Nhận thông báo đơn mới trong ứng dụng, qua thông báo đẩy (Web Push), Telegram và email
- Gửi bài đăng mới (hoặc chia sẻ thẳng từ ứng dụng Facebook trên Android); hệ thống tự trích xuất thay đổi để chủ quán xác nhận từng dòng
- Yêu cầu gỡ thông tin về quán

**Quản trị viên**
- Nhập nguồn dữ liệu (ảnh bảng giá, bài đăng, danh sách quán); fanpage của quán được thu thập tự động hai lần mỗi ngày
- Duyệt đề xuất do AI sinh ra, xem cạnh nguồn gốc
- Duyệt yêu cầu nhận quán và yêu cầu gỡ thông tin, theo dõi và chạy lại tác vụ lỗi

## Điểm kỹ thuật chính

- **AI luôn có người duyệt.** Mọi kết quả AI đi qua một đường: nguồn → tác vụ → đề xuất → duyệt → dữ liệu chính thức. Worker kết nối cơ sở dữ liệu bằng một role không có quyền ghi bảng chính thức, nên kể cả khi mã nguồn lỗi, kết quả AI cũng không thể bỏ qua bước duyệt.
- **Chống đặt trùng ở tầng cơ sở dữ liệu.** Đơn đặt lưu khoảng thời gian `tstzrange` với exclusion constraint; hai yêu cầu đặt cùng lúc thì chỉ một đơn thành công.
- **Hàng đợi tác vụ trong PostgreSQL.** Dùng `FOR UPDATE SKIP LOCKED` và `LISTEN/NOTIFY`, không cần message broker riêng.
- **Tìm bằng câu: quy tắc trước, AI sau.** Bộ phân tích quy tắc hiểu số người, giá, phường, ngày giờ; chỉ khi câu còn phần chưa hiểu mới gọi mô hình ngôn ngữ (giới hạn 3 giây, có bộ nhớ đệm và giới hạn lượt). Kết quả AI được kiểm tra theo danh sách cho phép rồi chuyển thành bộ lọc thường, không bao giờ thành SQL; lỗi hoặc quá giờ thì tìm theo từ khóa.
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

Docker chỉ chạy hạ tầng (cơ sở dữ liệu, kho S3, Adminer, Mailpit); backend và frontend chạy trực tiếp trên máy để tự nạp lại khi sửa mã.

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
Khởi động API Server trước Worker. Worker cần `GEMINI_API_KEY` trong `.env` (lấy ở Google AI Studio) để đọc ảnh và bài đăng; thiếu khóa thì tác vụ AI báo lỗi ở trang Tác vụ, các phần khác vẫn chạy. Model mặc định `gemini-3.6-flash`, đổi bằng `GEMINI_MODEL`. Để chạy dev chỉ cần điền `GEMINI_API_KEY` (nên đặt thêm `JWT_SECRET`); khóa VAPID và Telegram là tùy chọn, các biến khác trong `.env.example` đã có giá trị mặc định hoặc chưa dùng tới.

**Đổi nhà cung cấp mô hình:** các handler chỉ gọi `LlmGateway`; `SpringAiLlmGateway` lo phần chung (prompt, ảnh, đọc JSON), phần riêng của nhà cung cấp nằm trong một lớp `LlmProvider` (hiện có `GeminiProvider`). Thêm nhà cung cấp khác (OpenAI, Anthropic...) = thêm starter Spring AI tương ứng vào `pom.xml`, viết một lớp `LlmProvider` trong `llm/provider`, rồi đặt `LLM_PROVIDER` (ví dụ `openai`).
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
| Mailpit (hộp thư thử) | http://localhost:8025, SMTP `localhost:1025` |

Tài khoản mẫu (mật khẩu `matkhau123`): `admin@example.com`, `chuquan@example.com`, `khach@example.com`.

**Thử pipeline AI:** đăng nhập `admin@example.com`, vào **Quản trị → Nguồn**, chọn quán, tải lên một ảnh bảng giá. Vài giây sau (khoảng 8–10 giây với Gemini Flash) nguồn hiện "Có thông tin mới" kèm nút **Duyệt**. Trang duyệt đặt ảnh gốc cạnh bảng giá đề xuất, tô màu khung giá mới hoặc đổi giá; sửa được trước khi duyệt. Duyệt xong, trang quán hiện giá mới kèm nguồn và ngày đăng. Trang **Tác vụ** liệt kê tác vụ lỗi và cho chạy lại.

**Thử tìm bằng câu:** gõ vào ô tìm quán ở trang chủ, ví dụ `6 người dưới 200k ở Cầu Giấy`, `nhóm 10 người tối mai từ 8h đến 10h`, `quán rẻ đang mở gần tôi`. Dòng **Đã hiểu** liệt kê các điều kiện, bấm × để bỏ từng cái; bảng bộ lọc bên dưới cũng được điền sẵn để sửa tiếp. Câu thường do quy tắc hiểu ngay; câu khó hơn mới nhờ Gemini (ghi "nhờ AI"). Gõ tên quán thì vẫn tìm theo tên như cũ. API Server cần `GEMINI_API_KEY` cho phần AI; thiếu thì phần chưa hiểu được tìm theo từ khóa.

**Thử thu thập fanpage:** tạo tài khoản Apify, lấy API token điền vào `APIFY_TOKEN` trong `.env`, khởi động lại Worker. Vào **Quản trị → Fanpage**, bấm **Thu thập ngay** ở một quán (một lượt mất khoảng 1–3 phút). Worker chỉ lấy bài của chính trang (không lấy bình luận), lần đầu lấy bài trong 14 ngày gần nhất, các lần sau lấy bài mới hơn lần trước. Mỗi bài thành một nguồn rồi đi qua pipeline đọc bài như bài tải lên tay; bài có giá hoặc ưu đãi thành đề xuất ở trang **Đề xuất**. Sau khi duyệt, trang quán ghi "Từ fanpage · chưa được quán xác nhận" kèm link bài gốc. Có token thì worker tự thu thập lúc 07:30 và 19:30 hằng ngày.

**Thử luồng chủ quán:**
- Đăng nhập `chuquan@example.com` (đã là chủ quán mẫu), vào **Quán của tôi**:
  - sửa thông tin, giờ mở cửa (hỗ trợ khung qua đêm và mở 24 giờ), phòng và bảng giá. Lưu là công bố ngay với xuất xứ "chủ quán nhập".
  - **Gửi bài mới**: dán nội dung bài hoặc tải ảnh bảng giá. Worker đọc bài rồi so với dữ liệu đang hiển thị.
    - Không có gì mới: chủ quán nhận thông báo, không phải làm gì thêm.
    - Có thay đổi: đề xuất chờ chủ quán xác nhận. Trang **Xác nhận thay đổi** liệt kê từng dòng "cũ → mới" để chấp nhận, sửa giá hoặc bỏ. Phần được chấp nhận công bố với xuất xứ "chủ quán xác nhận". Nếu dữ liệu quán vừa đổi, trang so lại trước khi ghi.
  - Sau 3 ngày chưa xác nhận, hệ thống nhắc một lần; sau 7 ngày, đề xuất chuyển sang hàng chờ quản trị viên (tác vụ `owner_follow_up` chạy mỗi giờ).
- Người dùng khác nhận quán từ trang quán ("Bạn là chủ quán này?"), kèm ảnh hoặc PDF bằng chứng. Quản trị viên duyệt ở **Quản trị → Nhận quán**; yêu cầu gỡ thông tin xử lý ở **Quản trị → Yêu cầu gỡ**.
- Mỗi thông báo trong ứng dụng cũng được gửi email. Khi chạy dev, email nằm trong Mailpit (http://localhost:8025). Để `SMTP_HOST` trống thì bỏ qua gửi email.

**Thử đặt phòng:**
- Đăng nhập `khach@example.com`, mở trang quán mẫu, bấm **Đặt phòng**. Lưới có mỗi hàng là một phòng, mỗi cột là một giờ; ô trống ghi giá mỗi giờ. Bấm các ô liền nhau trên cùng một hàng, bấm **Tiếp tục** để xem giá chi tiết (khung vắt qua mốc đổi giá được tách dòng), rồi gửi đơn.
- Đơn ở trạng thái chờ và giữ chỗ 15 phút; mỗi tài khoản có tối đa 2 đơn chờ. Hai người đặt cùng một ô thì chỉ một đơn thành công, người còn lại nhận thông báo "vừa có người đặt" và lưới tự tải lại.
- Chủ quán (`chuquan@example.com`) mở **Quán của tôi → Lịch đặt**: xác nhận hoặc từ chối đơn chờ; bấm một khối đơn để xem SĐT, giá, gia hạn hoặc hủy; bấm ô trống để ghi khách đến trực tiếp hoặc khóa khung giờ.
- Tác vụ `booking_tick` chạy mỗi phút: nhắc chủ quán khi đơn chờ quá 10 phút, tự hủy đơn quá 15 phút chưa xác nhận, chuyển đơn đã qua giờ sang hoàn thành. Đơn của khách xem ở **Đơn của tôi**.

**Thông báo đẩy và Telegram** (bật trong trang **Tài khoản → Nhận thông báo**; thiếu cấu hình thì kênh đó được bỏ qua, các kênh khác vẫn chạy):
- Web Push: tạo cặp khóa VAPID rồi điền `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY` vào `.env`, khởi động lại API Server và Worker.

  ```bash
  npx web-push generate-vapid-keys
  ```

  Chrome và Edge trên máy tính nhận được thông báo khi chạy ở `http://localhost:3000`. Điện thoại cần HTTPS (dùng tunnel như phần PWA bên dưới); trên iPhone (iOS 16.4 trở lên) phải thêm trang vào Màn hình chính rồi mở từ đó.
- Telegram: nhắn @BotFather lệnh `/newbot` để tạo bot, điền token vào `TELEGRAM_BOT_TOKEN` và tên bot (không có `@`) vào `TELEGRAM_BOT_USERNAME`. Worker nhận tin nhắn bằng long polling nên không cần địa chỉ công khai. Trong trang Tài khoản bấm **Kết nối Telegram**, Telegram mở bot, bấm **Start** là xong.

**PWA và chia sẻ từ Android:** trang có manifest và service worker nên cài được như ứng dụng. Trên Android, sau khi cài, "Music Box" xuất hiện trong menu Chia sẻ: chia sẻ bài hoặc ảnh từ Facebook sẽ mở trang **Gửi bài mới** đã điền sẵn nội dung. Trình duyệt chỉ cho cài khi trang chạy qua HTTPS (trừ `localhost`), nên muốn thử trên điện thoại thì đưa frontend ra HTTPS, ví dụ:

```bash
cloudflared tunnel --url http://localhost:3000    # hoặc ngrok http 3000
```

Mở địa chỉ HTTPS trên Chrome Android, chọn **Cài đặt ứng dụng**, rồi chia sẻ một bài từ ứng dụng Facebook và chọn Music Box.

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
- Số điện thoại của khách chỉ trả về cho chủ quán của quán được đặt; lịch trống công khai không chứa tên hay SĐT.
- Khóa riêng VAPID và token Telegram chỉ Worker đọc. Đăng xuất sẽ gỡ đăng ký thông báo đẩy của trình duyệt đó, để máy dùng chung không nhận thông báo của tài khoản cũ.
- Dữ liệu seed khảo sát chỉ dùng để phát triển và kiểm thử.
