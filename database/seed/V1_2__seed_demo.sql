-- =====================================================================
-- Demo data (fake): accounts, one owned demo venue, rooms, prices, one booking.
-- Dev only. Password for all three accounts: matkhau123
-- =====================================================================

INSERT INTO users (email, password_hash, display_name, phone, role) VALUES
  ('admin@example.com',   '$2a$10$H5WN18gEG6j7NLy.VSacyem64KOW73t4FV2Y1BUGYPrQ93E71Pr8O', 'Quản trị viên', NULL,         'ADMIN'),
  ('chuquan@example.com', '$2a$10$H5WN18gEG6j7NLy.VSacyem64KOW73t4FV2Y1BUGYPrQ93E71Pr8O', 'Chủ quán mẫu',  '0900000001', 'USER'),
  ('khach@example.com',   '$2a$10$H5WN18gEG6j7NLy.VSacyem64KOW73t4FV2Y1BUGYPrQ93E71Pr8O', 'Khách mẫu',     '0900000002', 'USER');

-- Demo venue (fake name and address) owned by chuquan@example.com
INSERT INTO venues (owner_id, name, slug, address_norm, ward, location, phone)
SELECT id, 'Music Box Mẫu - Cầu Giấy', 'music-box-mau-cau-giay',
       'Số 1 Ngõ 1 Dịch Vọng Hậu, Phường Cầu Giấy, Hà Nội', 'Cầu Giấy',
       ST_SetSRID(ST_MakePoint(105.7826, 21.0309), 4326)::geography, '0900000001'
FROM users WHERE email = 'chuquan@example.com';

-- Open 09:00 - 02:00 daily (overnight)
INSERT INTO opening_hours (venue_id, weekday, open_time, close_time)
SELECT v.id, d, '09:00', '02:00'
FROM venues v, generate_series(1, 7) AS d
WHERE v.slug = 'music-box-mau-cau-giay';

INSERT INTO room_types (venue_id, name, min_capacity, max_capacity)
SELECT v.id, t.name, t.min_c, t.max_c
FROM venues v, (VALUES ('Couple box', 1, 2), ('Family box', 4, 6)) AS t (name, min_c, max_c)
WHERE v.slug = 'music-box-mau-cau-giay';

INSERT INTO rooms (venue_id, room_type_id, name)
SELECT v.id, rt.id, t.room
FROM venues v
JOIN (VALUES ('Phòng 1', 'Couple box'), ('Phòng 2', 'Couple box'), ('Phòng 3', 'Family box')) AS t (room, type) ON true
JOIN room_types rt ON rt.venue_id = v.id AND rt.name = t.type
WHERE v.slug = 'music-box-mau-cau-giay';

INSERT INTO sources (venue_id, kind, channel, content_text, posted_at, result)
SELECT id, 'OWNER', 'OWNER_SUBMIT', 'Bảng giá do chủ quán nhập', '2026-12-01+07', 'CHANGED'
FROM venues WHERE slug = 'music-box-mau-cau-giay';

INSERT INTO price_lists (venue_id, source_id, origin, effective_from, confirmed_at)
SELECT v.id, s.id, 'OWNER', '2026-12-01', '2026-12-01'
FROM venues v JOIN sources s ON s.venue_id = v.id
WHERE v.slug = 'music-box-mau-cau-giay';

-- 18:00 - 02:00 past midnight (end_time < start_time)
INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
SELECT pl.id, rt.id, t.days::smallint[], t.s::time, t.e::time, t.price
FROM venues v
JOIN price_lists pl ON pl.venue_id = v.id AND pl.status = 'ACTIVE'
JOIN (VALUES
  ('Couple box', '{1,2,3,4}', '09:00', '18:00', 30000),
  ('Couple box', '{1,2,3,4}', '18:00', '02:00', 50000),
  ('Couple box', '{5,6,7}',   '09:00', '18:00', 40000),
  ('Couple box', '{5,6,7}',   '18:00', '02:00', 60000),
  ('Family box', '{1,2,3,4}', '09:00', '18:00', 60000),
  ('Family box', '{1,2,3,4}', '18:00', '02:00', 90000),
  ('Family box', '{5,6,7}',   '09:00', '18:00', 70000),
  ('Family box', '{5,6,7}',   '18:00', '02:00', 110000)
) AS t (type, days, s, e, price) ON true
JOIN room_types rt ON rt.venue_id = v.id AND rt.name = t.type
WHERE v.slug = 'music-box-mau-cau-giay';

-- One confirmed booking: Room 1, 19:00 - 21:00 tomorrow (Vietnam time)
INSERT INTO bookings (room_id, user_id, kind, period, status, price_total, price_detail, price_list_id, contact_phone)
SELECT r.id, u.id, 'ONLINE',
       tstzrange((current_date + 1 + time '19:00') AT TIME ZONE 'Asia/Ho_Chi_Minh',
                 (current_date + 1 + time '21:00') AT TIME ZONE 'Asia/Ho_Chi_Minh'),
       'CONFIRMED', 100000,
       '[{"from": "19:00", "to": "21:00", "price_per_hour": 50000, "amount": 100000}]'::jsonb,
       pl.id, '0900000002'
FROM rooms r
JOIN venues v ON v.id = r.venue_id
JOIN price_lists pl ON pl.venue_id = v.id AND pl.status = 'ACTIVE'
JOIN users u ON u.email = 'khach@example.com'
WHERE v.slug = 'music-box-mau-cau-giay' AND r.name = 'Phòng 1';

-- ---------------------------------------------------------------------
-- Quick checks in Adminer/psql:
-- 1) Overlapping booking in the same room -> error 23P01 (exclusion_violation)
-- INSERT INTO bookings (room_id, user_id, kind, period, status, expires_at)
-- SELECT room_id, user_id, 'ONLINE', tstzrange(lower(period) + interval '1 hour', upper(period) + interval '1 hour'),
--        'PENDING', now() + interval '15 minutes' FROM bookings LIMIT 1;
--
-- 2) Back-to-back booking -> valid because ranges are [)
-- INSERT INTO bookings (room_id, kind, period, status)
-- SELECT room_id, 'WALK_IN', tstzrange(upper(period), upper(period) + interval '1 hour'), 'CONFIRMED' FROM bookings LIMIT 1;
