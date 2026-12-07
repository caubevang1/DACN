# Cơ sở dữ liệu

Lược đồ (20 bảng): `backend/src/main/resources/db/migration/`:
- `V1__init.sql`: 19 bảng
- `V2__search.sql`: hàm và chỉ mục tra cứu
- `V3__owner.sql`: bảng `removal_requests` và vài cột cho luồng chủ quán
- `V4__booking.sql`: quyền cho worker liên kết Telegram và xóa đăng ký push hết hạn, chỉ mục GiST `(room_id, period)` cho lưới lịch

## Chạy trên máy

Cần Docker Desktop. Từ thư mục gốc dự án:

```
docker compose up -d
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=api,dev
```

1. Lần khởi tạo đầu, container PostgreSQL tạo hai role `musicbox_api`, `musicbox_worker` (`deploy/db/00_roles.sh`).
2. Khi API Server khởi động, Flyway (chạy bằng user chủ sở hữu `musicbox`) áp dụng `V1__init.sql`.
3. Với profile `dev`, Flyway nạp thêm `database/seed/V1_1__seed_survey_2026_10.sql` và `V1_2__seed_demo.sql`.
   Môi trường khác không bật `dev` nên không có dữ liệu mẫu.

- Xem dữ liệu: http://localhost:8081 (Adminer). System `PostgreSQL`, Server `db`, User `musicbox`, Password `musicbox_dev`, Database `musicbox`.
- Kết nối trực tiếp: `localhost:5433`. Có thể đăng nhập bằng `musicbox_api` / `api_dev` hoặc `musicbox_worker` / `worker_dev` để thử phân quyền.
- Dựng lại từ đầu: `docker compose down -v`, `docker compose up -d`, rồi chạy lại API Server. Lệnh này xóa toàn bộ dữ liệu.

Mật khẩu ở trên chỉ dùng cho máy phát triển (đổi trong `.env`); cổng chỉ mở trên `127.0.0.1`.

## Phân quyền

| Role | Dùng bởi | Quyền |
|---|---|---|
| `musicbox` | Flyway | chủ sở hữu lược đồ |
| `musicbox_api` | profile `api` | đọc ghi mọi bảng nghiệp vụ |
| `musicbox_worker` | profile `worker` | chỉ đọc dữ liệu chính thức; ghi `sources`, `proposals`, `jobs`, `notifications`; cập nhật vài cột (`sources.result`, `proposals.status`, `proposals.reminded_at`, `notifications.channel_status`, `bookings.status`, `users.telegram_*`...); xóa `push_subscriptions` khi dịch vụ push báo đăng ký đã hết hạn |

Worker không ghi được `reviewer_id` nên không thể tự chuyển đề xuất sang `APPROVED`/`REJECTED` (CHECK trên `proposals` chặn).

## Luồng pipeline AI

```
sources ──(cùng transaction)──► jobs ──LISTEN/NOTIFY──► Worker ──► proposals (PENDING) ──duyệt──► price_lists / events / venues
```

1. Quản trị viên tải ảnh hoặc dán bài đăng: tệp lưu vào kho S3, rồi một transaction thêm `sources` và `jobs` (`extract_price`, `read_post`). Trigger `jobs_notify` gửi `pg_notify('jobs', type)` để worker thức ngay; worker vẫn quét dự phòng mỗi 15 giây.
2. Worker nhận tác vụ bằng `FOR UPDATE SKIP LOCKED` (nhiều luồng, nhiều tiến trình không giành nhau), khóa 5 phút; tác vụ chạy quá hạn được nhận lại. Lỗi tạm thời thử lại sau 1, 5, 30 phút, quá 4 lần chạy thì `FAILED` (chạy lại ở trang Tác vụ).
3. Gọi Gemini nằm ngoài transaction; kết quả qua kiểm tra quy tắc (khung giờ chồng nhau, giá thiếu đơn vị "30" → 30.000 đ, thiếu sức chứa) rồi mới thành đề xuất. `input_hash` + `prompt_version` là khóa chống trùng: chạy lại cùng ảnh không sinh đề xuất mới. Bảng giá giống hệt bảng hiện tại → `sources.result = NO_NEW_INFO`.
4. Duyệt (API Server, một transaction): khóa đề xuất và quán, so `data_version` với bản quản trị viên đã xem, áp dụng, tăng `data_version`, ghi `audit_log`. Bảng giá cũ thành `SUPERSEDED`, bảng mới `ACTIVE` với `origin = AI`, `source_id`, `confirmed_at` = ngày đăng nguồn.
5. Quy tắc 30 ngày: bảng giá chủ quán đăng hoặc xác nhận trong 30 ngày chỉ bị thay bởi bài mới hơn trên fanpage chính thức của quán (`venue_pages`); nguồn khác bị tự từ chối khi bấm duyệt, lý do ghi ở `review_note`.

### Thu thập fanpage

```
07:30 / 19:30 ──► jobs (crawl, dedup crawl:<quán>:<ngày>:am|pm) ──► Worker ──► Apify ──► sources (APIFY) + jobs (read_post) ──► đề xuất
```

1. Tác vụ định kỳ của worker thêm một tác vụ `crawl` cho mỗi `venue_pages` của quán `ACTIVE` chưa kết nối Graph API. Khóa chống trùng theo quán, ngày và lượt nên nhiều worker cùng chạy cũng không nhân đôi. Thiếu `APIFY_TOKEN` thì không thêm tác vụ. Quản trị viên bấm **Thu thập ngay** thì khóa là `crawl:manual:<trang>:<phút>`.
2. `crawl` gọi Apify lấy bài của trang mới hơn `last_post_at` (lần đầu: 14 ngày), chỉ bài của trang, không lấy bình luận. Ảnh đầu tiên của bài (JPG/PNG/WebP, tối đa 10 MB) lưu vào S3.
3. Mỗi bài mới: một transaction thêm `sources` (`kind = POST`, `channel = APIFY`, `external_post_id`) với `ON CONFLICT (external_post_id) DO NOTHING` và tác vụ `read_post`; bài đã có thì bỏ qua. Cuối cùng cập nhật `venue_pages.last_post_at`. Role worker chỉ cần INSERT `sources`/`jobs` và UPDATE cột `last_post_at`, đã cấp sẵn trong V1.
4. Lỗi 401/403/402 (token sai, hết hạn mức) là lỗi vĩnh viễn, ghi ở trang Tác vụ và trang Fanpage; lỗi mạng, 5xx thử lại như mọi tác vụ.
5. Nguồn `APIFY` được coi là bài trên fanpage chính thức khi áp quy tắc 30 ngày. Trang quán ghi "Từ fanpage · chưa được quán xác nhận" cho bảng giá và sự kiện đến từ nguồn này.

### Chủ quán gửi bài và xác nhận

```
sources (OWNER_SUBMIT) ──► read_post ──► so với dữ liệu hiện tại ─┬─ không khác ──► NO_NEW_INFO + thông báo
                                                                  └─ có khác ───► proposals (AWAITING_OWNER) + thông báo CHANGES_TO_CONFIRM
chủ quán xác nhận từng dòng (API Server) ──► price_lists / events (origin OWNER_CONFIRMED)
```

1. Bài chủ quán gửi lưu với `kind = OWNER`, `channel = OWNER_SUBMIT` và luôn chạy `read_post`, nên đọc được cả bảng giá lẫn sự kiện. Bài chỉ có đường dẫn bị từ chối, vì không đọc được Facebook.
2. Worker vẫn không ghi được dữ liệu chính thức. Đề xuất để ở `AWAITING_OWNER`, rồi worker ghi một dòng `notifications` và một tác vụ `send_notification` trong cùng transaction.
3. Mỗi lần mở trang xác nhận, API Server so lại đề xuất với bảng giá hiện tại (`PriceDiff`, bằng mã, không dùng mô hình) thành các dòng có khóa ổn định: loại phòng + ngày + giờ.
4. Chủ quán gửi quyết định cho từng dòng: chấp nhận (có thể sửa giá) hoặc bỏ.
5. Server khóa quán, so `data_version`; lệch thì trả 409 để trang so lại. Sau đó server áp các quyết định lên dữ liệu **hiện tại** và kiểm tra lại bằng `PriceRuleChecker` trước khi ghi.
6. Đề xuất được đóng với `reviewer_id` là chủ quán.
7. Tác vụ định kỳ `owner_follow_up` (mỗi giờ):
   - Sau 3 ngày chưa xác nhận: ghi `reminded_at` và nhắc chủ quán một lần.
   - Sau 7 ngày: chuyển đề xuất sang `PENDING` để quản trị viên duyệt. Quy tắc 30 ngày không áp cho bài của chính chủ quán.
8. Chủ quán sửa trực tiếp ở cổng chủ quán: bảng giá công bố ngay với `origin = OWNER`. Mọi thao tác đều ghi `audit_log`.

Nhận quán (`owner_claims`) và gỡ thông tin (`removal_requests`) đều kèm bằng chứng (ảnh hoặc PDF trong kho S3, chỉ quản trị viên xem được).
- Duyệt một yêu cầu nhận quán sẽ gán `venues.owner_id` và tự từ chối các yêu cầu khác đang chờ cho cùng quán.
- Yêu cầu gỡ được xử lý theo phạm vi:
  - `VENUE`: ẩn quán.
  - `PRICE_LIST`: bảng giá đang dùng thành `SUPERSEDED`.
  - `EVENTS`: xóa sự kiện đang và sắp diễn ra.

Tác vụ khác: `geocode_venue` (chuẩn hóa địa chỉ theo quy tắc, ca khó nhờ Gemini, tra tọa độ bằng Nominatim, đề xuất `ADDRESS`), `scan_duplicates` (cặp quán cách nhau dưới 100 m hoặc trùng số điện thoại; tên thương hiệu gần giống → đề xuất `MERGE` theo quy tắc, vùng lửng mới hỏi Gemini).

## Luồng đặt phòng

```
khách chọn ô ──► POST /api/bookings ──► bookings (PENDING, giữ 15 phút) + thông báo NEW_BOOKING cho chủ quán
chủ quán: xác nhận ──► CONFIRMED │ từ chối / hủy ──► CANCELLED (OWNER_REJECTED / OWNER_CANCELLED)
booking_tick (mỗi phút): nhắc ở phút 10 · quá hạn ──► CANCELLED (EXPIRED) · qua giờ kết thúc ──► COMPLETED
```

1. Tạo đơn chạy trong một transaction:
   - Khóa dòng `users` của khách (`FOR UPDATE`), rồi đếm đơn chờ còn hạn; tối đa 2 đơn.
   - Kiểm tra bước 30 phút, thời lượng tối thiểu, giờ mở cửa bằng `venue_open_during`.
   - Tính giá theo từng đoạn 30 phút với luật giá của loại phòng (luật qua đêm thuộc ngày bắt đầu). Các đoạn liền nhau cùng mức gộp thành dòng `price_detail`.
   - Trước khi thêm, các đơn chờ đã quá hạn của phòng đó được hủy ngay, vì exclusion constraint vẫn tính chúng.
2. Hai yêu cầu cùng khung giờ: exclusion constraint `bookings_no_overlap` chặn đơn thứ hai, lỗi `23P01` trả 409 `SLOT_TAKEN`.
3. Một đơn được tính là đang giữ chỗ khi `CONFIRMED`, hoặc `PENDING` với `expires_at > now()`. Khách đến trực tiếp (`WALK_IN`) và khung khóa (`BLOCK`) là đơn `CONFIRMED` không có `user_id`.
4. Gia hạn đổi `upper(period)` và tính lại giá; chồng lên đơn sau cũng trả 409.
5. Tác vụ `booking_tick` dùng lại một dòng `jobs` (khóa chống trùng cố định, mỗi phút chuyển lại sang `PENDING`) thay vì thêm dòng mới mỗi phút. Worker chỉ có quyền đổi `bookings.status` và `cancel_reason`.
6. Mỗi thông báo tạo một tác vụ `send_notification`. Worker gửi lần lượt qua push, Telegram rồi email, và ghi kết quả từng kênh vào `notifications.channel_status` (`SENT`, `SKIPPED`, `FAILED`). Khi chạy lại, kênh đã `SENT` hoặc `SKIPPED` được bỏ qua. Dịch vụ push trả 404/410 thì đăng ký đó bị xóa.

## Dữ liệu seed (chỉ dev)

`V1_1__seed_survey_2026_10.sql`: khảo sát tháng 10/2026, đọc thủ công từ Google Maps và fanpage công khai.
Chỉ dùng để phát triển và kiểm thử, không xuất bản khi chưa được quán xác nhận.

| Bảng | Số dòng |
|---|---|
| `chains` | 9 |
| `venues` | 68 (56 `ACTIVE`, 11 `HIDDEN` chưa chắc là music box, 1 `CLOSED`, 1 `MERGED`) |
| `venue_pages` | 31 |
| `opening_hours` | 399 |
| `room_types` / `price_rules` | 3 / 12 (bảng giá Lici 153 Trần Đại Nghĩa) |
| `events` | 3 |

`V1_2__seed_demo.sql`: dữ liệu giả để thử đăng nhập và đặt lịch. Ba tài khoản `admin@example.com`, `chuquan@example.com`,
`khach@example.com`, mật khẩu `matkhau123`; quán "Music Box Mẫu - Cầu Giấy" có 3 phòng, bảng giá qua nửa đêm và một đơn.

Còn thiếu: 45 quán của sheet 1 trong file `music_box_ha_noi.xlsx`, hai bảng giá Music Box 68 Cầu Giấy và ON TOP,
giờ mở cửa của 5 quán ghi giờ khác nhau theo ngày (xem chú thích trong tệp seed).

## Vài truy vấn thử

```sql
-- 5 quán gần một điểm (kinh độ, vĩ độ)
SELECT name, ward,
       round(ST_Distance(location, ST_SetSRID(ST_MakePoint(105.7826, 21.0382), 4326)::geography)) AS met
FROM venues
WHERE status = 'ACTIVE' AND location IS NOT NULL
ORDER BY location <-> ST_SetSRID(ST_MakePoint(105.7826, 21.0382), 4326)::geography
LIMIT 5;

-- Quán cho 2 người, tối thứ 6 lúc 20:00, giá không quá 100.000 (tính cả khung giờ qua nửa đêm)
SELECT v.name, rt.name AS phong, p.price_per_hour
FROM venues v
JOIN price_lists pl ON pl.venue_id = v.id AND pl.status = 'ACTIVE'
JOIN price_rules p  ON p.price_list_id = pl.id
JOIN room_types rt  ON rt.id = p.room_type_id
WHERE 2 BETWEEN rt.min_capacity AND rt.max_capacity
  AND 5 = ANY (p.day_group)
  AND CASE WHEN p.start_time < p.end_time
           THEN time '20:00' >= p.start_time AND time '20:00' < p.end_time
           ELSE time '20:00' >= p.start_time OR  time '20:00' < p.end_time END
  AND p.price_per_hour <= 100000;

-- Tìm không dấu
SELECT name FROM venues WHERE unaccent(lower(name)) LIKE '%man mat%';
```

## Hiệu năng tra cứu

Yêu cầu: truy vấn tra cứu và tìm gần trả về dưới 500 ms. Script `database/perf/search_explain.sql` chạy `EXPLAIN (ANALYZE, BUFFERS)` cho đúng các câu SQL backend sinh ra:

```bash
docker compose exec -T db psql -U musicbox -d musicbox < database/perf/search_explain.sql
```

Kết quả đo trên dữ liệu seed (71 quán, PostgreSQL 16 + PostGIS 3.4 trong Docker, máy phát triển):

| Truy vấn | Kế hoạch chính | Thời gian thực thi |
|---|---|---|
| Tìm gần 3 km, sắp theo khoảng cách | Bitmap Index Scan `venues_location_gist` | 17,1 ms |
| Tìm tên không dấu "man mat" | Seq Scan (bảng nhỏ, planner bỏ qua `venues_name_search_trgm`) | 1,4 ms |
| Lọc 5 người + giá ≤ 120k + tối thứ 6 19:00–23:00 | Index Scan `price_lists_one_active`, `venues_pkey` | 2,1 ms |
| Quán đang mở lúc 01:00 (giờ qua đêm) | Seq Scan + `venue_open_at` | 1,1 ms |
| Chi tiết quán theo slug + bảng giá | Seq Scan (bảng nhỏ) | 0,1 ms |

Cả vòng HTTP cũng được kiểm tra bằng test `SearchPerformanceTests` (7 truy vấn chính, lần chậm nhất trong 5 lần phải < 500 ms).
Khi số quán tăng, chỉ mục trigram `venues_name_search_trgm` và chỉ mục `UNIQUE (slug)` sẽ được planner dùng thay cho Seq Scan.
