# Cơ sở dữ liệu

Lược đồ (19 bảng): `backend/src/main/resources/db/migration/V1__init.sql`.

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
| `musicbox_worker` | profile `worker` | chỉ đọc dữ liệu chính thức; ghi `sources`, `proposals`, `jobs`, `notifications`; cập nhật vài cột (`sources.result`, `proposals.status`, `bookings.status`...) |

Worker không ghi được `reviewer_id` nên không thể tự chuyển đề xuất sang `APPROVED`/`REJECTED` (CHECK trên `proposals` chặn).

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
