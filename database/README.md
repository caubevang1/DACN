# Cơ sở dữ liệu

Lược đồ (19 bảng): `backend/src/main/resources/db/migration/V1__init.sql`.

## Chạy trên máy

Cần Docker Desktop. Từ thư mục gốc `DACN`:

```
docker compose up -d
```

Lần chạy đầu, PostgreSQL lần lượt:
1. tạo role `musicbox_api`, `musicbox_worker` (`deploy/db/00_roles.sh`),
2. tạo lược đồ từ `V1__init.sql`,
3. nạp `database/seed/V1_1__seed_survey_2026_10.sql` và `V1_2__seed_demo.sql`.

- Xem dữ liệu: http://localhost:8081 (Adminer). System `PostgreSQL`, Server `db`, User `musicbox`, Password `musicbox_dev`, Database `musicbox`.
- Kết nối trực tiếp: `localhost:5433`. Có thể đăng nhập bằng `musicbox_api` / `api_dev` hoặc `musicbox_worker` / `worker_dev` để thử phân quyền.
- Dựng lại từ đầu: `docker compose down -v` rồi `docker compose up -d`. Lệnh này xóa toàn bộ dữ liệu.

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

## Khi có backend (tuần 1)

Flyway (profile `api`, user `musicbox`) quản lý lược đồ; ở profile `dev` thêm location `filesystem:../database/seed`
để nạp seed. Khi đó bỏ ba dòng mount `20_schema.sql`, `30_seed_survey.sql`, `31_seed_demo.sql` trong `docker-compose.yml`
(giữ `00_roles.sh`) rồi `docker compose down -v`.
