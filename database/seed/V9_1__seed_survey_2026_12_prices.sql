-- =====================================================================
-- December 2026 survey, second pass: coordinates and room-type price lists from the shared sheet "Music box Hà Nội"
-- (main tab: Vĩ độ / Kinh độ; tab "Giá theo loại phòng": one row per room type, days, time window and price).
-- DEVELOPMENT AND TESTING ONLY; do not publish without venue confirmation.
-- Loaded only in dev (Flyway location filesystem:../database/seed), after V9 so existing dev data is kept.
-- Generated from the sheet by a conversion script; edit this file directly from now on.
--
-- Rules:
--   coordinates from the sheet replace the stored ones; pins the sheet marks as unsure are left out
--   prices come only from the "Giá theo loại phòng" tab; promotions, opening and planned prices are not price lists
--   room types of a venue are named S, M, L, XL, XXL by maximum, then minimum capacity (as frontend/lib/booking/sizes.ts);
--   the capacity is the venue's own,
--   so an S of one venue is not the S of another. A room with no known maximum capacity is left out
--   when the room split changes between time slots (Ocean: 1-4/5-8 before 19h, 1-2/3/4-5/6-8 after), one set of rooms
--   is the common refinement of all ranges and each room takes the price of the range holding it in each slot
--   days: T2-T5 {1..4}, T6-CN {5,6,7}, T2-T6 {1..5}, T7-CN {6,7}, no day given = every day; "& lễ" is stored as the
--   weekend days only, holidays are a note in the source (no holiday calendar yet, as in the AI pipeline)
--   "trước Xh" starts at opening time, "sau Xh" / "late" ends at closing time (24h venues: 00:00; unknown: 00:00);
--   a 24h venue whose first slot starts later (Man Mát Station, 07:00) has its last slot run on until then
--   Vibing (open until 07:00): 00:00-07:00 = the evening price of that night + its "phụ thu sau 0h", on the next day
--   surcharges, food and drink fees are notes in the source, not rules; every price is VND per hour per room
--   venues with a stored price list: the old list becomes SUPERSEDED and its room types are renamed to S, M, L...
-- =====================================================================

-- Coordinates from Google Maps pins (83 venues; the others already match the stored point)
UPDATE venues v
SET location = ST_SetSRID(ST_MakePoint(t.lng, t.lat), 4326)::geography,
    data_version = v.data_version + 1
FROM (VALUES
  ('star-music-box', 105.828621, 21.034416),
  ('music-box-ho-tay', 105.8068582, 21.0633363),
  ('music-box-tay-ho', 105.8092964, 21.060963),
  ('si-me-music-box-2', 105.8104659, 21.0664745),
  ('moodi-music-box-long-bien', 105.870495, 21.0459808),
  ('meli-musicbox', 105.891216, 21.0565899),
  ('piggy-melody-music-box', 105.8778038, 21.0385993),
  ('bingbox-musicbox-duong-khue', 105.7738776, 21.0353565),
  ('home-box-studio', 105.7863149, 21.0355661),
  ('karaoke-royal-ktv', 105.7999648, 21.031185),
  ('maika-music-box-tran-thai-tong', 105.7896761, 21.0357913),
  ('maruko-musicbox', 105.7970457, 21.0093618),
  ('music-box-xuan-thuy', 105.7869741, 21.0360754),
  ('musicbox-68-cau-giay', 105.8008222, 21.0314186),
  ('musicbox-monaco', 105.7913319, 21.0317206),
  ('muzic-box-cau-giay-music-box-cau-giay', 105.786294, 21.0421525),
  ('novax-music-box', 105.7824617, 21.041658),
  ('novax-music-box-139-cau-giay', 105.7990609, 21.0317876),
  ('royal-music-box', 105.7853935, 21.0378688),
  ('squid-music-box', 105.7836659, 21.0340241),
  ('beatbox-vietnam-musicbox', 105.8293239, 21.0043309),
  ('chup-chill-music-box-nguyen-chi-thanh', 105.8057685, 21.0213511),
  ('h-zone-music-box-duong-lang', 105.8183901, 21.0038036),
  ('kyuti-musicbox-tay-son', 105.8256032, 21.0104652),
  ('man-mat-music-box-dang-van-ngu', 105.8325454, 21.0108832),
  ('music-box-neon-nest', 105.8095488, 21.0202986),
  ('music-box-nguyen-van-tuyet', 105.821954, 21.0074346),
  ('muzic-box-chua-lang-music-box-chua-lang', 105.8069688, 21.0254621),
  ('muzic-box-nam-dong-music-box-nam-dong', 105.8334325, 21.0137694),
  ('playik-music-box-nguyen-van-tuyet', 105.820752, 21.009166),
  ('si-me-music-box-3', 105.8053812, 21.0209176),
  ('sugoi-music-box', 105.8255086, 21.010546),
  ('vox-box-music-box-photobooth', 105.8315908, 21.0076196),
  ('dam-so-musicbox', 105.8371618, 21.0229948),
  ('akang-recording-le-thanh-nghi', 105.8506215, 21.0033817),
  ('mix-musicbox-2', 105.8483425, 21.0034873),
  ('muzic-box-kinh-te-quoc-dan-music-box-karaoke-box-music-box-ktqd', 105.8475899, 20.9986502),
  ('playik-music-box-bach-mai', 105.8508252, 21.0013483),
  ('tune-on-music-box', 105.85044, 21.000908),
  ('dingdong-station', 105.8755408, 20.9846147),
  ('gala-music-box', 105.8698945, 20.9750282),
  ('macoliz-recording-macoliz-box', 105.8718406, 20.9850937),
  ('music-box-pho-vong', 105.8414246, 20.992549),
  ('novax-musicbox-vinh-hung', 105.8792728, 20.9914686),
  ('sola-music-box', 105.8169678, 20.975466),
  ('td-music-box', 105.8715817, 20.9851953),
  ('wow-musicbox', 105.8472452, 20.9866664),
  ('musicbox-2', 105.8376533, 20.9843656),
  ('mix-musicbox', 105.8042359, 20.992588),
  ('ocean-music-box', 105.8000692, 20.9895468),
  ('playik-music-box-nguyen-trai', 105.8047735, 20.9930019),
  ('music-box-cham-zone', 105.7975227, 20.9826688),
  ('akang-recording-phung-khoang', 105.7902627, 20.9868386),
  ('boom-music-box', 105.7728096, 21.0289591),
  ('moonlight-music-box', 105.773681, 21.029235),
  ('music-box-icool-dragon-x-gaming-dream-billiards', 105.7319523, 21.0545567),
  ('music-box-my-dinh', 105.768969, 21.0290519),
  ('muzic-box-phung-khoang-music-box-phung-khoang', 105.7911301, 20.9869125),
  ('white-music-box', 105.7387486, 21.0406688),
  ('chup-chill-doan-ke-thien', 105.7759573, 21.0417037),
  ('hm-musicbox-photobooth', 105.7617613, 21.0434056),
  ('music-box-cau-dien', 105.7405759, 21.0499141),
  ('on-top-music-box', 105.7668832, 21.0446314),
  ('son-ca-musicbox-cau-dien', 105.763268, 21.0470682),
  ('bingbox-musicbox-pho-xom', 105.7568141, 20.9405787),
  ('home-box-studio-ha-dong', 105.7841996, 20.9728385),
  ('lici-musicbox-ha-dong', 105.785936, 20.982842),
  ('meii-music-box', 105.7842358, 20.9793448),
  ('music-box-ha-dong', 105.7889508, 20.9824861),
  ('muzic-box-van-quan', 105.7895569, 20.9785584),
  ('tani-music-box-duong-noi', 105.7438166, 20.9833163),
  ('aly-music-box', 105.9396953, 21.0094133),
  ('jino-music-box-photobooth', 105.9442044, 21.0019808),
  ('macoliz-music-box-gia-lam', 105.9383396, 21.0083638),
  ('muzic-box-trau-quy-music-box-nong-nghiep', 105.9354296, 21.0110076),
  ('rumix-music-box', 105.9366544, 21.0078171),
  ('maoo-music-box', 105.8479396, 21.1622104),
  ('phieu-music-box', 105.8469308, 21.169098),
  ('k-music-box-photobooth', 105.7613448, 21.1644071),
  ('chill-music-box', 105.859797, 20.8660738),
  ('tani-music-box', 105.8616625, 20.8678026),
  ('mix-musicbox-thanh-oai', 105.7776367, 20.8126924),
  ('melody-music-box', 105.6065116, 21.0226913)
) AS t (slug, lng, lat)
WHERE v.slug = t.slug;

-- Pins not entered (unsure): the admin geocode job can propose them
--   bingbox-musicbox-2: ghim Maps tên "Karaoke Hồng Tiến", cần xác nhận
--   beat9-music-box-photobooth: ghim tên "Music box - Photobooth Phương Mai", chưa chắc là BEAT9
--   gem-music-box: ghim tên "GEMBOX Music", cần xác nhận
--   music-box-ba-vi: tọa độ gần đúng, Maps không có ghim (giữ tọa độ gần đúng đã lưu)
-- No coordinates in the sheet:
--   ss-music-box: Không tìm thấy trên Maps
--   sky-box-recording: Không tìm thấy trên Maps
--   meca-recording: Link Maps cũ hỏng, tìm không ra
--   chup-chill-hoang-ngan: Không tìm thấy trên Maps
--   lux-music-box-thuong-dinh: Không tìm thấy trên Maps
--   chuoi-music-box: Không tìm thấy trên Maps
--   musicbox-monaco-trieu-khuc: Không tìm thấy trên Maps
--   muzic-box-plus-phung-khoang: Không có ghim riêng (Maps trả về Muzic Box Phùng Khoang)
--   sing-box-phung-khoang: Link Maps cũ trỏ sai quán (Karaoke Sing KTV); không tìm thấy
--   xteen-musicbox-phung-khoang: Không tìm thấy trên Maps
--   xinhsing-music-box-photobooth: Không tìm thấy trên Maps
--   karaoke-box-ktv: Link Maps hỏng, quán có thể đã gỡ

-- Venues with a stored price list: rename their room types to the common S, M, L... names and supersede the old list
UPDATE room_types rt SET name = t.new_name
FROM venues v, (VALUES
  ('musicbox-68-cau-giay', 'Box 1', 'S'),
  ('musicbox-68-cau-giay', 'Box 2-3', 'M'),
  ('musicbox-68-cau-giay', 'Box 4-6', 'L'),
  ('musicbox-68-cau-giay', 'Box 7-10', 'XL'),
  ('lici-music-box', 'S-Box', 'S'),
  ('lici-music-box', 'M-Box', 'M'),
  ('lici-music-box', 'L-Box', 'L')
) AS t (slug, old_name, new_name)
WHERE v.slug = t.slug AND rt.venue_id = v.id AND rt.name = t.old_name;

UPDATE price_lists pl SET status = 'SUPERSEDED'
FROM venues v
WHERE pl.venue_id = v.id AND pl.status = 'ACTIVE' AND v.slug IN ('lici-music-box', 'musicbox-68-cau-giay');

-- Room types (73); the comment gives the name the venue uses
INSERT INTO room_types (venue_id, name, min_capacity, max_capacity)
SELECT v.id, t.name, t.min_c, t.max_c
FROM (VALUES
  ('music-box-ho-tay', 'S', 1, 3),  -- Box 1-3 người
  ('music-box-ho-tay', 'M', 4, 6),  -- Box 4-6 người
  ('ika-music-box', 'S', 1, 3),  -- Small room
  ('ika-music-box', 'M', 4, 6),  -- Medium room
  ('lici-music-box-hoang-ngan', 'S', 1, 2),  -- S-Box
  ('lici-music-box-hoang-ngan', 'M', 3, 4),  -- M-Box
  ('lici-music-box-hoang-ngan', 'L', 5, 7),  -- L-Box + Nintendo
  ('man-mat-music-box-cau-giay', 'S', 2, 2),  -- Music box Couple
  ('man-mat-music-box-cau-giay', 'M', 1, 3),  -- Music box Small
  ('man-mat-music-box-cau-giay', 'L', 4, 7),  -- Music box Big
  ('music-box-xuan-thuy', 'S', 1, 1),  -- Raw Box
  ('music-box-xuan-thuy', 'M', 2, 3),  -- Noise Box
  ('music-box-xuan-thuy', 'L', 4, 5),  -- Static Box
  ('music-box-xuan-thuy', 'XL', 6, 8),  -- Power Box
  ('royal-music-box', 'S', 1, 4),  -- Regular Room
  ('royal-music-box', 'M', 4, 8),  -- VIP Room
  ('sing-box-hn', 'S', 1, 2),  -- Phòng Small
  ('sing-box-hn', 'M', 3, 5),  -- Phòng Big
  ('chup-chill-music-box-nguyen-chi-thanh', 'S', 1, 4),  -- Small room
  ('chup-chill-music-box-nguyen-chi-thanh', 'M', 4, 7),  -- Medium room
  ('chup-chill-music-box-nguyen-chi-thanh', 'L', 6, 12),  -- Big room
  ('music-box-nguyen-van-tuyet', 'S', 1, 2),  -- S Box
  ('music-box-nguyen-van-tuyet', 'M', 3, 4),  -- M Box
  ('sugoi-music-box', 'S', 1, 3),  -- Phòng 1-3 người
  ('vox-box-music-box-photobooth', 'S', 1, 2),  -- RED
  ('vox-box-music-box-photobooth', 'M', 3, 4),  -- RUBY
  ('vox-box-music-box-photobooth', 'L', 5, 7),  -- ROYAL
  ('music-box-pho-vong', 'S', 1, 1),  -- Raw Box
  ('music-box-pho-vong', 'M', 2, 3),  -- Noise Box
  ('music-box-pho-vong', 'L', 4, 5),  -- Static Box
  ('music-box-pho-vong', 'XL', 6, 8),  -- Power Box
  ('music-box-vu-tong-phan', 'S', 1, 1),  -- Raw Box
  ('music-box-vu-tong-phan', 'M', 2, 3),  -- Noise Box
  ('music-box-vu-tong-phan', 'L', 4, 5),  -- Static Box
  ('music-box-vu-tong-phan', 'XL', 6, 8),  -- Power Box
  ('ocean-music-box', 'S', 1, 2),
  ('ocean-music-box', 'M', 3, 3),
  ('ocean-music-box', 'L', 4, 4),
  ('ocean-music-box', 'XL', 5, 5),
  ('ocean-music-box', 'XXL', 6, 8),
  ('tmt-music-box', 'S', 1, 3),  -- Phòng 1-3 người
  ('tmt-music-box', 'M', 4, 5),  -- Phòng 4-5 người
  ('tmt-music-box', 'L', 6, 8),  -- Phòng 6-8 người
  ('vibing-musicbox', 'S', 1, 2),  -- Box 1-3 người
  ('vibing-musicbox', 'M', 2, 4),  -- Box 2-4 người
  ('vibing-musicbox', 'L', 4, 6),  -- Box 4-6 người
  ('vibing-musicbox', 'XL', 6, 8),  -- Box VIP 6-8 người
  ('vibing-musicbox', 'XXL', 8, 12),  -- Box VIP 8-12 người
  ('man-mat-station-music-box', 'S', 2, 2),  -- Couple
  ('man-mat-station-music-box', 'M', 1, 3),  -- Small
  ('man-mat-station-music-box', 'L', 4, 7),  -- Big
  ('music-box-my-dinh', 'S', 1, 1),  -- Raw Box
  ('music-box-my-dinh', 'M', 2, 3),  -- Noise Box
  ('music-box-my-dinh', 'L', 4, 5),  -- Static Box
  ('music-box-my-dinh', 'XL', 6, 8),  -- Power Box
  ('xteen-musicbox-phung-khoang', 'S', 1, 2),  -- Small Box
  ('xteen-musicbox-phung-khoang', 'M', 3, 5),  -- Medium Box
  ('chup-chill-doan-ke-thien', 'S', 1, 3),  -- Phòng nhỏ
  ('chup-chill-doan-ke-thien', 'M', 4, 7),  -- Phòng nhỡ
  ('chup-chill-doan-ke-thien', 'L', 6, 15),  -- Phòng to
  ('gem-music-box', 'S', 1, 3),  -- VIP1
  ('gem-music-box', 'M', 4, 6),  -- VIP2
  ('gem-music-box', 'L', 6, 8),  -- Luxury
  ('gem-music-box', 'XL', 8, 12),  -- Box 5D
  ('music-box-cau-dien', 'S', 1, 3),  -- Box 1-3 người
  ('music-box-cau-dien', 'M', 4, 6),  -- Box 4-6 người
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'S', 1, 3),  -- Box 1-3 người
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'M', 4, 6),  -- Box 4-6 người
  ('music-box-ha-dong', 'S', 1, 3),  -- Box 1-3 người
  ('music-box-ha-dong', 'M', 4, 6),  -- Box 4-6 người
  ('maoo-music-box', 'S', 1, 2),  -- Small Box
  ('maoo-music-box', 'M', 3, 5),  -- Medium Box
  ('maoo-music-box', 'L', 6, 12)  -- Party Box
) AS t (slug, name, min_c, max_c)
JOIN venues v USING (slug);

-- Sources and price lists (27 venues), read on 14-15/12/2026
WITH t (slug, kind, url, content, effective_from) AS (VALUES
  ('music-box-ho-tay', 'POST', 'https://www.facebook.com/studiohathanh/videos/760709316341742/',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/studiohathanh), bài #35, chữ (bài video); đọc ngày 14–15/12/2026. Ghi chú: Đồng giá mọi box; Lễ tết, cuối tuần không tăng giá; page chung chuỗi Music Box Hà Thành.',
   date '2026-12-15'),
  ('ika-music-box', 'IMAGE', 'https://www.facebook.com/profile.php?id=61558126550642',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61558126550642), bài #11, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Bảng giá điều chỉnh từ 01/02/2026.',
   date '2026-02-01'),
  ('lici-music-box-hoang-ngan', 'IMAGE', 'https://www.facebook.com/profile.php?id=61581578790262',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61581578790262), bài #14, ảnh; đọc ngày 14–15/12/2026. Ghi chú: "Bảng giá tri ân" (đã giảm 10-20% so với giá gốc). Nhập giá gốc, không dùng "Bảng giá tri ân" (giảm 10-20% cho khách cũ).',
   date '2026-01-02'),
  ('man-mat-music-box-cau-giay', 'IMAGE', 'https://www.facebook.com/manmatstationhyq',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/manmatstationhyq), bài #31, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Phụ thu người thứ 7 phòng Big 40k/người; đồ ăn ngoài 40k; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú). Không nhập: Cine & Nintendo Couple (phòng xem phim/Nintendo, không phải phòng hát); Cine & Nintendo Big (phòng xem phim/Nintendo, không phải phòng hát).',
   date '2026-12-15'),
  ('music-box-xuan-thuy', 'IMAGE', 'https://www.facebook.com/MusicBoxHaNoi',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/MusicBoxHaNoi), bài #42, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Page chung MSBox; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15'),
  ('musicbox-68-cau-giay', 'IMAGE', 'https://www.facebook.com/profile.php?id=61574696213272',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61574696213272), bài #78, ảnh; đọc ngày 14–15/12/2026.',
   date '2026-12-15'),
  ('royal-music-box', 'IMAGE', 'https://www.facebook.com/profile.php?id=61579007412028',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61579007412028), bài #165, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Bảng giá recording; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15'),
  ('sing-box-hn', 'POST', 'https://www.facebook.com/profile.php?id=61586492109304',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61586492109304), bài #3, chữ trong bài; đọc ngày 14–15/12/2026. Ghi chú: Chỉ có một phần giá (bài bảo xem ảnh bảng giá nhưng không có ảnh trong bài).',
   date '2026-12-15'),
  ('chup-chill-music-box-nguyen-chi-thanh', 'POST', 'https://www.facebook.com/profile.php?id=61557929162957',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61557929162957), bài #19, chữ trong bài; đọc ngày 14–15/12/2026. Ghi chú: Giá cuối tuần khung 10h-18h khác một chút; chỉ nhập giá T2-T6; giá cuối tuần khác (chưa rõ), không nhập.',
   date '2026-12-15'),
  ('music-box-nguyen-van-tuyet', 'IMAGE', 'https://www.facebook.com/MSBgenzbox',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/MSBgenzbox), bài #27, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Bảng giá áp dụng từ 14/12/2024. Không nhập: L Box (trên 5 người).',
   date '2024-12-14'),
  ('sugoi-music-box', 'POST', 'https://www.facebook.com/sugoi.music.box',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/sugoi.music.box), bài #2, chữ trong bài; đọc ngày 14–15/12/2026. Ghi chú: Đồng giá mọi phòng; Giảm 10% khi đánh giá Google Maps hoặc khách thân thiết trên 10 lần. Không nhập: Phòng từ 4 người (từ 4 người).',
   date '2026-12-15'),
  ('vox-box-music-box-photobooth', 'IMAGE', 'https://www.facebook.com/profile.php?id=61585024678200',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61585024678200), bài #107, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Từ người thứ 8 phụ thu 30K/người.',
   date '2026-12-15'),
  ('lici-music-box', 'IMAGE', 'https://www.facebook.com/profile.php?id=61573898308321',
   'Bảng giá theo loại phòng. Ảnh ''Bảng giá tri ân'' trên fanpage LiCi MusicBox, áp dụng từ 2/1/2026 tại CS 153 Trần Đại Nghĩa; là giá đã giảm 10–20% cho khách cũ (giá gốc: S 39/59/89–99K, M 39/79/119–129K, L 59/89/139–159K) Ghi chú: Giá lấy từ dữ liệu sheet có sẵn: "Bảng giá tri ân" áp dụng từ 2/1/2026 tại CS 153 Trần Đại Nghĩa. Nhập giá gốc, không dùng "Bảng giá tri ân" (giảm 10-20% cho khách cũ).',
   date '2026-01-02'),
  ('music-box-pho-vong', 'IMAGE', 'https://www.facebook.com/MusicBoxHaNoi',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/MusicBoxHaNoi), bài #42, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Page chung MSBox; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15'),
  ('music-box-vu-tong-phan', 'IMAGE', 'https://www.facebook.com/MusicBoxHaNoi',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/MusicBoxHaNoi), bài #42, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Page chung MSBox; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15'),
  ('ocean-music-box', 'POST', 'https://www.facebook.com/profile.php?id=61563552790791',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61563552790791), bài #4, chữ trong bài; đọc ngày 14–15/12/2026. Ghi chú: 2 giờ chỉ 70k; Không phụ thu ngày Tết; 2 giờ chỉ 140k; loại phòng chia theo số người khác nhau giữa các khung giờ: dùng chung một bộ phòng, mỗi phòng lấy giá của nhóm chứa nó trong từng khung. Không nhập: Phòng 6-8 người Sau 19h: giá "150-180k/giờ" không rõ.',
   date '2026-12-15'),
  ('tmt-music-box', 'POST', 'https://www.facebook.com/profile.php?id=61562209021729',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61562209021729), bài #10, chữ trong bài; đọc ngày 14–15/12/2026. Ghi chú: Mang đồ ăn, nước uống từ ngoài vào thu phí 500k (trừ bánh sinh nhật).',
   date '2026-12-15'),
  ('vibing-musicbox', 'IMAGE', 'https://www.facebook.com/profile.php?id=61586323888228',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61586323888228), bài #117, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Phụ thu sau 0h: box 1-3/2-4 người 10k; box 4-6/6-8/8-12 người 20k; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú); phụ thu sau 0h được tính vào giá theo giờ của khung 00:00-07:00 (giá tối của đêm đó + phụ thu).',
   date '2026-12-15'),
  ('man-mat-station-music-box', 'IMAGE', 'https://www.facebook.com/manmatstationndc',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/manmatstationndc), bài #14, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Phụ thu từ người thứ 8 trong Big room 40K/người; đồ ăn ngoài 40K.',
   date '2026-12-15'),
  ('music-box-my-dinh', 'IMAGE', 'https://www.facebook.com/MusicBoxHaNoi',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/MusicBoxHaNoi), bài #42, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Page chung MSBox; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15'),
  ('xteen-musicbox-phung-khoang', 'IMAGE', 'https://www.facebook.com/profile.php?id=61580667231876',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61580667231876), bài #16, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Đồ uống, snack 10.000-15.000đ; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú). Không nhập: Party Box (từ 6 người).',
   date '2026-12-15'),
  ('chup-chill-doan-ke-thien', 'POST', 'https://www.facebook.com/profile.php?id=100063634360483',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=100063634360483), bài #5, chữ trong bài; đọc ngày 14–15/12/2026. Ghi chú: Giá cuối tuần khung 10h-18h có thể thay đổi nhẹ; chỉ nhập giá T2-T6; giá cuối tuần khác (chưa rõ), không nhập.',
   date '2026-12-15'),
  ('gem-music-box', 'IMAGE', 'https://www.facebook.com/profile.php?id=61583282947517',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/profile.php?id=61583282947517), bài #10, ảnh; đọc ngày 14–15/12/2026. Ghi chú: 29 Văn Tiến Dũng; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15'),
  ('music-box-cau-dien', 'POST', 'https://www.facebook.com/studiohathanh/videos/760709316341742/',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/studiohathanh), bài #35, chữ (bài video); đọc ngày 14–15/12/2026. Ghi chú: Đồng giá mọi box; Lễ tết, cuối tuần không tăng giá; page chung chuỗi Music Box Hà Thành.',
   date '2026-12-15'),
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'POST', 'https://www.facebook.com/studiohathanh/videos/760709316341742/',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/studiohathanh), bài #35, chữ (bài video); đọc ngày 14–15/12/2026. Ghi chú: Đồng giá mọi box; Lễ tết, cuối tuần không tăng giá; page chung chuỗi Music Box Hà Thành.',
   date '2026-12-15'),
  ('music-box-ha-dong', 'POST', 'https://www.facebook.com/studiohathanh/videos/760709316341742/',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/studiohathanh), bài #35, chữ (bài video); đọc ngày 14–15/12/2026. Ghi chú: Đồng giá mọi box; Lễ tết, cuối tuần không tăng giá; page chung chuỗi Music Box Hà Thành.',
   date '2026-12-15'),
  ('maoo-music-box', 'IMAGE', 'https://www.facebook.com/Maoomusicboxdonganh',
   'Bảng giá theo loại phòng. Fanpage (https://www.facebook.com/Maoomusicboxdonganh), bài #34, ảnh; đọc ngày 14–15/12/2026. Ghi chú: Mở cửa 10h-22h30; giá cuối tuần áp dụng cả ngày lễ (hệ thống chưa có lịch ngày lễ, chỉ ghi chú).',
   date '2026-12-15')
), src AS (
  INSERT INTO sources (venue_id, kind, channel, url, content_text, collected_at, result)
  SELECT v.id, t.kind, 'ADMIN_UPLOAD', t.url, t.content, '2026-12-15+07', 'CHANGED'
  FROM t JOIN venues v USING (slug)
  RETURNING id, venue_id
)
INSERT INTO price_lists (venue_id, source_id, origin, effective_from, confirmed_at)
SELECT src.venue_id, src.id, 'ADMIN', t.effective_from, date '2026-12-15'
FROM src JOIN venues v ON v.id = src.venue_id JOIN t ON t.slug = v.slug;

-- Price rules (382)
INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour, unit_guessed)
SELECT pl.id, rt.id, t.days::smallint[], t.s::time, t.e::time, t.price, false
FROM (VALUES
  -- Music Box Hồ Tây
  ('music-box-ho-tay', 'S', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-ho-tay', 'S', '{1,2,3,4,5,6,7}', '17:00', '01:00', 90000),
  ('music-box-ho-tay', 'M', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-ho-tay', 'M', '{1,2,3,4,5,6,7}', '17:00', '01:00', 120000),
  -- IKA Recording studio
  ('ika-music-box', 'S', '{1,2,3,4,5}', '09:00', '14:00', 40000),
  ('ika-music-box', 'S', '{1,2,3,4,5}', '14:00', '18:00', 60000),
  ('ika-music-box', 'S', '{1,2,3,4,5}', '18:00', '00:00', 95000),
  ('ika-music-box', 'S', '{6,7}', '09:00', '14:00', 50000),
  ('ika-music-box', 'S', '{6,7}', '14:00', '18:00', 75000),
  ('ika-music-box', 'S', '{6,7}', '18:00', '00:00', 110000),
  ('ika-music-box', 'M', '{1,2,3,4,5}', '09:00', '14:00', 50000),
  ('ika-music-box', 'M', '{1,2,3,4,5}', '14:00', '18:00', 85000),
  ('ika-music-box', 'M', '{1,2,3,4,5}', '18:00', '00:00', 130000),
  ('ika-music-box', 'M', '{6,7}', '09:00', '14:00', 70000),
  ('ika-music-box', 'M', '{6,7}', '14:00', '18:00', 110000),
  ('ika-music-box', 'M', '{6,7}', '18:00', '00:00', 150000),
  -- Lici Music Box Hoàng Ngân
  ('lici-music-box-hoang-ngan', 'S', '{1,2,3,4}', '00:00', '12:00', 39000),
  ('lici-music-box-hoang-ngan', 'S', '{1,2,3,4}', '12:00', '18:00', 59000),
  ('lici-music-box-hoang-ngan', 'S', '{1,2,3,4}', '18:00', '00:00', 89000),
  ('lici-music-box-hoang-ngan', 'S', '{5,6,7}', '00:00', '12:00', 39000),
  ('lici-music-box-hoang-ngan', 'S', '{5,6,7}', '12:00', '18:00', 59000),
  ('lici-music-box-hoang-ngan', 'S', '{5,6,7}', '18:00', '00:00', 99000),
  ('lici-music-box-hoang-ngan', 'M', '{1,2,3,4}', '00:00', '12:00', 39000),
  ('lici-music-box-hoang-ngan', 'M', '{1,2,3,4}', '12:00', '18:00', 79000),
  ('lici-music-box-hoang-ngan', 'M', '{1,2,3,4}', '18:00', '00:00', 119000),
  ('lici-music-box-hoang-ngan', 'M', '{5,6,7}', '00:00', '12:00', 39000),
  ('lici-music-box-hoang-ngan', 'M', '{5,6,7}', '12:00', '18:00', 79000),
  ('lici-music-box-hoang-ngan', 'M', '{5,6,7}', '18:00', '00:00', 129000),
  ('lici-music-box-hoang-ngan', 'L', '{1,2,3,4}', '00:00', '12:00', 59000),
  ('lici-music-box-hoang-ngan', 'L', '{1,2,3,4}', '12:00', '18:00', 89000),
  ('lici-music-box-hoang-ngan', 'L', '{1,2,3,4}', '18:00', '00:00', 139000),
  ('lici-music-box-hoang-ngan', 'L', '{5,6,7}', '00:00', '12:00', 59000),
  ('lici-music-box-hoang-ngan', 'L', '{5,6,7}', '12:00', '18:00', 89000),
  ('lici-music-box-hoang-ngan', 'L', '{5,6,7}', '18:00', '00:00', 159000),
  -- Man Mát Music Box Cầu Giấy
  ('man-mat-music-box-cau-giay', 'M', '{1,2,3,4}', '09:00', '12:00', 35000),
  ('man-mat-music-box-cau-giay', 'M', '{1,2,3,4}', '12:00', '19:00', 55000),
  ('man-mat-music-box-cau-giay', 'M', '{1,2,3,4}', '19:00', '02:00', 95000),
  ('man-mat-music-box-cau-giay', 'M', '{5,6,7}', '09:00', '12:00', 45000),
  ('man-mat-music-box-cau-giay', 'M', '{5,6,7}', '12:00', '19:00', 75000),
  ('man-mat-music-box-cau-giay', 'M', '{5,6,7}', '19:00', '02:00', 105000),
  ('man-mat-music-box-cau-giay', 'S', '{1,2,3,4}', '09:00', '12:00', 45000),
  ('man-mat-music-box-cau-giay', 'S', '{1,2,3,4}', '12:00', '19:00', 75000),
  ('man-mat-music-box-cau-giay', 'S', '{1,2,3,4}', '19:00', '02:00', 105000),
  ('man-mat-music-box-cau-giay', 'S', '{5,6,7}', '09:00', '12:00', 55000),
  ('man-mat-music-box-cau-giay', 'S', '{5,6,7}', '12:00', '19:00', 85000),
  ('man-mat-music-box-cau-giay', 'S', '{5,6,7}', '19:00', '02:00', 115000),
  ('man-mat-music-box-cau-giay', 'L', '{1,2,3,4}', '09:00', '12:00', 55000),
  ('man-mat-music-box-cau-giay', 'L', '{1,2,3,4}', '12:00', '19:00', 95000),
  ('man-mat-music-box-cau-giay', 'L', '{1,2,3,4}', '19:00', '02:00', 125000),
  ('man-mat-music-box-cau-giay', 'L', '{5,6,7}', '09:00', '12:00', 75000),
  ('man-mat-music-box-cau-giay', 'L', '{5,6,7}', '12:00', '19:00', 105000),
  ('man-mat-music-box-cau-giay', 'L', '{5,6,7}', '19:00', '02:00', 135000),
  -- MUSIC BOX XUÂN THỦY
  ('music-box-xuan-thuy', 'S', '{1,2,3,4,5}', '11:00', '14:00', 15000),
  ('music-box-xuan-thuy', 'S', '{1,2,3,4,5}', '14:00', '18:00', 30000),
  ('music-box-xuan-thuy', 'S', '{1,2,3,4,5}', '18:00', '02:00', 60000),
  ('music-box-xuan-thuy', 'S', '{6,7}', '11:00', '14:00', 30000),
  ('music-box-xuan-thuy', 'S', '{6,7}', '14:00', '18:00', 60000),
  ('music-box-xuan-thuy', 'S', '{6,7}', '18:00', '02:00', 90000),
  ('music-box-xuan-thuy', 'M', '{1,2,3,4,5}', '11:00', '14:00', 27000),
  ('music-box-xuan-thuy', 'M', '{1,2,3,4,5}', '14:00', '18:00', 48000),
  ('music-box-xuan-thuy', 'M', '{1,2,3,4,5}', '18:00', '02:00', 90000),
  ('music-box-xuan-thuy', 'M', '{6,7}', '11:00', '14:00', 48000),
  ('music-box-xuan-thuy', 'M', '{6,7}', '14:00', '18:00', 69000),
  ('music-box-xuan-thuy', 'M', '{6,7}', '18:00', '02:00', 125000),
  ('music-box-xuan-thuy', 'L', '{1,2,3,4,5}', '11:00', '14:00', 32000),
  ('music-box-xuan-thuy', 'L', '{1,2,3,4,5}', '14:00', '18:00', 58000),
  ('music-box-xuan-thuy', 'L', '{1,2,3,4,5}', '18:00', '02:00', 125000),
  ('music-box-xuan-thuy', 'L', '{6,7}', '11:00', '14:00', 58000),
  ('music-box-xuan-thuy', 'L', '{6,7}', '14:00', '18:00', 79000),
  ('music-box-xuan-thuy', 'L', '{6,7}', '18:00', '02:00', 145000),
  ('music-box-xuan-thuy', 'XL', '{1,2,3,4,5}', '11:00', '14:00', 48000),
  ('music-box-xuan-thuy', 'XL', '{1,2,3,4,5}', '14:00', '18:00', 69000),
  ('music-box-xuan-thuy', 'XL', '{1,2,3,4,5}', '18:00', '02:00', 145000),
  ('music-box-xuan-thuy', 'XL', '{6,7}', '11:00', '14:00', 65000),
  ('music-box-xuan-thuy', 'XL', '{6,7}', '14:00', '18:00', 90000),
  ('music-box-xuan-thuy', 'XL', '{6,7}', '18:00', '02:00', 165000),
  -- MUSICBOX 68 CẦU GIẤY
  ('musicbox-68-cau-giay', 'S', '{1,2,3,4,5}', '00:00', '14:00', 15000),
  ('musicbox-68-cau-giay', 'S', '{1,2,3,4,5}', '14:00', '18:00', 30000),
  ('musicbox-68-cau-giay', 'S', '{1,2,3,4,5}', '18:00', '00:00', 60000),
  ('musicbox-68-cau-giay', 'S', '{6,7}', '00:00', '14:00', 30000),
  ('musicbox-68-cau-giay', 'S', '{6,7}', '14:00', '18:00', 60000),
  ('musicbox-68-cau-giay', 'S', '{6,7}', '18:00', '00:00', 90000),
  ('musicbox-68-cau-giay', 'M', '{1,2,3,4,5}', '00:00', '14:00', 25000),
  ('musicbox-68-cau-giay', 'M', '{1,2,3,4,5}', '14:00', '18:00', 45000),
  ('musicbox-68-cau-giay', 'M', '{1,2,3,4,5}', '18:00', '00:00', 85000),
  ('musicbox-68-cau-giay', 'M', '{6,7}', '00:00', '14:00', 45000),
  ('musicbox-68-cau-giay', 'M', '{6,7}', '14:00', '18:00', 65000),
  ('musicbox-68-cau-giay', 'M', '{6,7}', '18:00', '00:00', 90000),
  ('musicbox-68-cau-giay', 'L', '{1,2,3,4,5}', '00:00', '14:00', 30000),
  ('musicbox-68-cau-giay', 'L', '{1,2,3,4,5}', '14:00', '18:00', 55000),
  ('musicbox-68-cau-giay', 'L', '{1,2,3,4,5}', '18:00', '00:00', 115000),
  ('musicbox-68-cau-giay', 'L', '{6,7}', '00:00', '14:00', 35000),
  ('musicbox-68-cau-giay', 'L', '{6,7}', '14:00', '18:00', 75000),
  ('musicbox-68-cau-giay', 'L', '{6,7}', '18:00', '00:00', 120000),
  ('musicbox-68-cau-giay', 'XL', '{1,2,3,4,5}', '00:00', '14:00', 45000),
  ('musicbox-68-cau-giay', 'XL', '{1,2,3,4,5}', '14:00', '18:00', 65000),
  ('musicbox-68-cau-giay', 'XL', '{1,2,3,4,5}', '18:00', '00:00', 135000),
  ('musicbox-68-cau-giay', 'XL', '{6,7}', '00:00', '14:00', 60000),
  ('musicbox-68-cau-giay', 'XL', '{6,7}', '14:00', '18:00', 85000),
  ('musicbox-68-cau-giay', 'XL', '{6,7}', '18:00', '00:00', 150000),
  -- Royal Music Box
  ('royal-music-box', 'S', '{1,2,3,4}', '09:00', '13:00', 39000),
  ('royal-music-box', 'S', '{1,2,3,4}', '13:00', '19:00', 79000),
  ('royal-music-box', 'S', '{1,2,3,4}', '19:00', '00:00', 99000),
  ('royal-music-box', 'S', '{5,6,7}', '09:00', '13:00', 59000),
  ('royal-music-box', 'S', '{5,6,7}', '13:00', '19:00', 99000),
  ('royal-music-box', 'S', '{5,6,7}', '19:00', '00:00', 119000),
  ('royal-music-box', 'M', '{1,2,3,4}', '09:00', '13:00', 59000),
  ('royal-music-box', 'M', '{1,2,3,4}', '13:00', '19:00', 99000),
  ('royal-music-box', 'M', '{1,2,3,4}', '19:00', '00:00', 119000),
  ('royal-music-box', 'M', '{5,6,7}', '09:00', '13:00', 79000),
  ('royal-music-box', 'M', '{5,6,7}', '13:00', '19:00', 119000),
  ('royal-music-box', 'M', '{5,6,7}', '19:00', '00:00', 139000),
  -- SING BOX HN
  ('sing-box-hn', 'M', '{1,2,3,4,5}', '12:00', '18:00', 60000),
  ('sing-box-hn', 'M', '{1,2,3,4,5}', '18:00', '00:00', 85000),
  ('sing-box-hn', 'S', '{1,2,3,4,5}', '09:00', '12:00', 15000),
  -- Chúp Chill Music Box Nguyễn Chí Thanh
  ('chup-chill-music-box-nguyen-chi-thanh', 'S', '{1,2,3,4,5}', '10:00', '18:00', 59000),
  ('chup-chill-music-box-nguyen-chi-thanh', 'S', '{1,2,3,4,5}', '18:00', '05:00', 89000),
  ('chup-chill-music-box-nguyen-chi-thanh', 'M', '{1,2,3,4,5}', '10:00', '18:00', 89000),
  ('chup-chill-music-box-nguyen-chi-thanh', 'M', '{1,2,3,4,5}', '18:00', '05:00', 139000),
  ('chup-chill-music-box-nguyen-chi-thanh', 'L', '{1,2,3,4,5}', '10:00', '18:00', 139000),
  ('chup-chill-music-box-nguyen-chi-thanh', 'L', '{1,2,3,4,5}', '18:00', '05:00', 199000),
  -- Music Box Nguyễn Văn Tuyết
  ('music-box-nguyen-van-tuyet', 'S', '{1,2,3,4,5}', '10:00', '18:00', 40000),
  ('music-box-nguyen-van-tuyet', 'S', '{1,2,3,4,5}', '18:00', '23:45', 80000),
  ('music-box-nguyen-van-tuyet', 'S', '{6,7}', '10:00', '18:00', 60000),
  ('music-box-nguyen-van-tuyet', 'S', '{6,7}', '18:00', '23:45', 90000),
  ('music-box-nguyen-van-tuyet', 'M', '{1,2,3,4,5}', '10:00', '18:00', 50000),
  ('music-box-nguyen-van-tuyet', 'M', '{1,2,3,4,5}', '18:00', '23:45', 100000),
  ('music-box-nguyen-van-tuyet', 'M', '{6,7}', '10:00', '18:00', 60000),
  ('music-box-nguyen-van-tuyet', 'M', '{6,7}', '18:00', '23:45', 120000),
  -- Sugoi Music Box
  ('sugoi-music-box', 'S', '{1,2,3,4,5,6,7}', '11:00', '17:00', 69000),
  ('sugoi-music-box', 'S', '{1,2,3,4,5,6,7}', '17:00', '02:00', 99000),
  -- VOX BOX - Music Box & Photobooth
  ('vox-box-music-box-photobooth', 'S', '{1,2,3,4}', '10:00', '12:00', 39000),
  ('vox-box-music-box-photobooth', 'S', '{1,2,3,4}', '12:00', '18:00', 79000),
  ('vox-box-music-box-photobooth', 'S', '{1,2,3,4}', '18:00', '00:00', 89000),
  ('vox-box-music-box-photobooth', 'S', '{5,6,7}', '10:00', '12:00', 39000),
  ('vox-box-music-box-photobooth', 'S', '{5,6,7}', '12:00', '18:00', 79000),
  ('vox-box-music-box-photobooth', 'S', '{5,6,7}', '18:00', '02:00', 99000),
  ('vox-box-music-box-photobooth', 'M', '{1,2,3,4}', '10:00', '12:00', 49000),
  ('vox-box-music-box-photobooth', 'M', '{1,2,3,4}', '12:00', '18:00', 89000),
  ('vox-box-music-box-photobooth', 'M', '{1,2,3,4}', '18:00', '00:00', 119000),
  ('vox-box-music-box-photobooth', 'M', '{5,6,7}', '10:00', '12:00', 49000),
  ('vox-box-music-box-photobooth', 'M', '{5,6,7}', '12:00', '18:00', 89000),
  ('vox-box-music-box-photobooth', 'M', '{5,6,7}', '18:00', '02:00', 129000),
  ('vox-box-music-box-photobooth', 'L', '{1,2,3,4}', '10:00', '12:00', 59000),
  ('vox-box-music-box-photobooth', 'L', '{1,2,3,4}', '12:00', '18:00', 99000),
  ('vox-box-music-box-photobooth', 'L', '{1,2,3,4}', '18:00', '00:00', 139000),
  ('vox-box-music-box-photobooth', 'L', '{5,6,7}', '10:00', '12:00', 59000),
  ('vox-box-music-box-photobooth', 'L', '{5,6,7}', '12:00', '18:00', 99000),
  ('vox-box-music-box-photobooth', 'L', '{5,6,7}', '18:00', '02:00', 159000),
  -- Lici Music Box
  ('lici-music-box', 'S', '{1,2,3,4}', '09:00', '12:00', 39000),
  ('lici-music-box', 'S', '{1,2,3,4}', '12:00', '18:00', 59000),
  ('lici-music-box', 'S', '{1,2,3,4}', '18:00', '00:00', 89000),
  ('lici-music-box', 'S', '{5,6,7}', '09:00', '12:00', 39000),
  ('lici-music-box', 'S', '{5,6,7}', '12:00', '18:00', 59000),
  ('lici-music-box', 'S', '{5,6,7}', '18:00', '00:00', 99000),
  ('lici-music-box', 'M', '{1,2,3,4}', '09:00', '12:00', 39000),
  ('lici-music-box', 'M', '{1,2,3,4}', '12:00', '18:00', 79000),
  ('lici-music-box', 'M', '{1,2,3,4}', '18:00', '00:00', 119000),
  ('lici-music-box', 'M', '{5,6,7}', '09:00', '12:00', 39000),
  ('lici-music-box', 'M', '{5,6,7}', '12:00', '18:00', 79000),
  ('lici-music-box', 'M', '{5,6,7}', '18:00', '00:00', 129000),
  ('lici-music-box', 'L', '{1,2,3,4}', '09:00', '12:00', 59000),
  ('lici-music-box', 'L', '{1,2,3,4}', '12:00', '18:00', 89000),
  ('lici-music-box', 'L', '{1,2,3,4}', '18:00', '00:00', 139000),
  ('lici-music-box', 'L', '{5,6,7}', '09:00', '12:00', 59000),
  ('lici-music-box', 'L', '{5,6,7}', '12:00', '18:00', 89000),
  ('lici-music-box', 'L', '{5,6,7}', '18:00', '00:00', 159000),
  -- Music Box Phố Vọng
  ('music-box-pho-vong', 'S', '{1,2,3,4,5}', '10:00', '14:00', 15000),
  ('music-box-pho-vong', 'S', '{1,2,3,4,5}', '14:00', '18:00', 30000),
  ('music-box-pho-vong', 'S', '{1,2,3,4,5}', '18:00', '00:00', 60000),
  ('music-box-pho-vong', 'S', '{6,7}', '10:00', '14:00', 30000),
  ('music-box-pho-vong', 'S', '{6,7}', '14:00', '18:00', 60000),
  ('music-box-pho-vong', 'S', '{6,7}', '18:00', '00:00', 90000),
  ('music-box-pho-vong', 'M', '{1,2,3,4,5}', '10:00', '14:00', 27000),
  ('music-box-pho-vong', 'M', '{1,2,3,4,5}', '14:00', '18:00', 48000),
  ('music-box-pho-vong', 'M', '{1,2,3,4,5}', '18:00', '00:00', 90000),
  ('music-box-pho-vong', 'M', '{6,7}', '10:00', '14:00', 48000),
  ('music-box-pho-vong', 'M', '{6,7}', '14:00', '18:00', 69000),
  ('music-box-pho-vong', 'M', '{6,7}', '18:00', '00:00', 125000),
  ('music-box-pho-vong', 'L', '{1,2,3,4,5}', '10:00', '14:00', 32000),
  ('music-box-pho-vong', 'L', '{1,2,3,4,5}', '14:00', '18:00', 58000),
  ('music-box-pho-vong', 'L', '{1,2,3,4,5}', '18:00', '00:00', 125000),
  ('music-box-pho-vong', 'L', '{6,7}', '10:00', '14:00', 58000),
  ('music-box-pho-vong', 'L', '{6,7}', '14:00', '18:00', 79000),
  ('music-box-pho-vong', 'L', '{6,7}', '18:00', '00:00', 145000),
  ('music-box-pho-vong', 'XL', '{1,2,3,4,5}', '10:00', '14:00', 48000),
  ('music-box-pho-vong', 'XL', '{1,2,3,4,5}', '14:00', '18:00', 69000),
  ('music-box-pho-vong', 'XL', '{1,2,3,4,5}', '18:00', '00:00', 145000),
  ('music-box-pho-vong', 'XL', '{6,7}', '10:00', '14:00', 65000),
  ('music-box-pho-vong', 'XL', '{6,7}', '14:00', '18:00', 90000),
  ('music-box-pho-vong', 'XL', '{6,7}', '18:00', '00:00', 165000),
  -- MUSIC BOX VŨ TÔNG PHAN
  ('music-box-vu-tong-phan', 'S', '{1,2,3,4,5}', '10:00', '14:00', 15000),
  ('music-box-vu-tong-phan', 'S', '{1,2,3,4,5}', '14:00', '18:00', 30000),
  ('music-box-vu-tong-phan', 'S', '{1,2,3,4,5}', '18:00', '23:00', 60000),
  ('music-box-vu-tong-phan', 'S', '{6,7}', '10:00', '14:00', 30000),
  ('music-box-vu-tong-phan', 'S', '{6,7}', '14:00', '18:00', 60000),
  ('music-box-vu-tong-phan', 'S', '{6,7}', '18:00', '23:00', 90000),
  ('music-box-vu-tong-phan', 'M', '{1,2,3,4,5}', '10:00', '14:00', 27000),
  ('music-box-vu-tong-phan', 'M', '{1,2,3,4,5}', '14:00', '18:00', 48000),
  ('music-box-vu-tong-phan', 'M', '{1,2,3,4,5}', '18:00', '23:00', 90000),
  ('music-box-vu-tong-phan', 'M', '{6,7}', '10:00', '14:00', 48000),
  ('music-box-vu-tong-phan', 'M', '{6,7}', '14:00', '18:00', 69000),
  ('music-box-vu-tong-phan', 'M', '{6,7}', '18:00', '23:00', 125000),
  ('music-box-vu-tong-phan', 'L', '{1,2,3,4,5}', '10:00', '14:00', 32000),
  ('music-box-vu-tong-phan', 'L', '{1,2,3,4,5}', '14:00', '18:00', 58000),
  ('music-box-vu-tong-phan', 'L', '{1,2,3,4,5}', '18:00', '23:00', 125000),
  ('music-box-vu-tong-phan', 'L', '{6,7}', '10:00', '14:00', 58000),
  ('music-box-vu-tong-phan', 'L', '{6,7}', '14:00', '18:00', 79000),
  ('music-box-vu-tong-phan', 'L', '{6,7}', '18:00', '23:00', 145000),
  ('music-box-vu-tong-phan', 'XL', '{1,2,3,4,5}', '10:00', '14:00', 48000),
  ('music-box-vu-tong-phan', 'XL', '{1,2,3,4,5}', '14:00', '18:00', 69000),
  ('music-box-vu-tong-phan', 'XL', '{1,2,3,4,5}', '18:00', '23:00', 145000),
  ('music-box-vu-tong-phan', 'XL', '{6,7}', '10:00', '14:00', 65000),
  ('music-box-vu-tong-phan', 'XL', '{6,7}', '14:00', '18:00', 90000),
  ('music-box-vu-tong-phan', 'XL', '{6,7}', '18:00', '23:00', 165000),
  -- Ocean Music Box
  ('ocean-music-box', 'S', '{1,2,3,4,5,6,7}', '10:00', '19:00', 50000),
  ('ocean-music-box', 'M', '{1,2,3,4,5,6,7}', '10:00', '19:00', 50000),
  ('ocean-music-box', 'L', '{1,2,3,4,5,6,7}', '10:00', '19:00', 50000),
  ('ocean-music-box', 'XL', '{1,2,3,4,5,6,7}', '10:00', '19:00', 80000),
  ('ocean-music-box', 'XXL', '{1,2,3,4,5,6,7}', '10:00', '19:00', 80000),
  ('ocean-music-box', 'S', '{1,2,3,4,5,6,7}', '19:00', '04:00', 80000),
  ('ocean-music-box', 'M', '{1,2,3,4,5,6,7}', '19:00', '04:00', 90000),
  ('ocean-music-box', 'L', '{1,2,3,4,5,6,7}', '19:00', '04:00', 120000),
  ('ocean-music-box', 'XL', '{1,2,3,4,5,6,7}', '19:00', '04:00', 120000),
  -- TMT music box
  ('tmt-music-box', 'S', '{1,2,3,4,5,6,7}', '09:00', '18:00', 60000),
  ('tmt-music-box', 'M', '{1,2,3,4,5,6,7}', '09:00', '18:00', 60000),
  ('tmt-music-box', 'L', '{1,2,3,4,5,6,7}', '09:00', '18:00', 80000),
  ('tmt-music-box', 'S', '{1,2,3,4,5,6,7}', '18:00', '05:00', 90000),
  ('tmt-music-box', 'M', '{1,2,3,4,5,6,7}', '18:00', '05:00', 110000),
  ('tmt-music-box', 'L', '{1,2,3,4,5,6,7}', '18:00', '05:00', 130000),
  -- Vibing MusicBox
  ('vibing-musicbox', 'S', '{1,2,3,4,5}', '11:00', '18:00', 39000),
  ('vibing-musicbox', 'S', '{1,2,3,4,5}', '18:00', '00:00', 79000),
  ('vibing-musicbox', 'S', '{2,3,4,5,6}', '00:00', '07:00', 89000),
  ('vibing-musicbox', 'M', '{1,2,3,4,5}', '11:00', '18:00', 39000),
  ('vibing-musicbox', 'M', '{1,2,3,4,5}', '18:00', '00:00', 89000),
  ('vibing-musicbox', 'M', '{2,3,4,5,6}', '00:00', '07:00', 99000),
  ('vibing-musicbox', 'L', '{1,2,3,4,5}', '11:00', '18:00', 59000),
  ('vibing-musicbox', 'L', '{1,2,3,4,5}', '18:00', '00:00', 139000),
  ('vibing-musicbox', 'L', '{2,3,4,5,6}', '00:00', '07:00', 159000),
  ('vibing-musicbox', 'XL', '{1,2,3,4,5}', '11:00', '18:00', 79000),
  ('vibing-musicbox', 'XL', '{1,2,3,4,5}', '18:00', '00:00', 169000),
  ('vibing-musicbox', 'XL', '{2,3,4,5,6}', '00:00', '07:00', 189000),
  ('vibing-musicbox', 'XXL', '{1,2,3,4,5}', '11:00', '18:00', 109000),
  ('vibing-musicbox', 'XXL', '{1,2,3,4,5}', '18:00', '00:00', 199000),
  ('vibing-musicbox', 'XXL', '{2,3,4,5,6}', '00:00', '07:00', 219000),
  ('vibing-musicbox', 'S', '{6,7}', '11:00', '18:00', 79000),
  ('vibing-musicbox', 'S', '{6,7}', '18:00', '00:00', 89000),
  ('vibing-musicbox', 'S', '{1,7}', '00:00', '07:00', 99000),
  ('vibing-musicbox', 'M', '{6,7}', '11:00', '18:00', 79000),
  ('vibing-musicbox', 'M', '{6,7}', '18:00', '00:00', 99000),
  ('vibing-musicbox', 'M', '{1,7}', '00:00', '07:00', 109000),
  ('vibing-musicbox', 'L', '{6,7}', '11:00', '18:00', 99000),
  ('vibing-musicbox', 'L', '{6,7}', '18:00', '00:00', 149000),
  ('vibing-musicbox', 'L', '{1,7}', '00:00', '07:00', 169000),
  ('vibing-musicbox', 'XL', '{6,7}', '11:00', '18:00', 119000),
  ('vibing-musicbox', 'XL', '{6,7}', '18:00', '00:00', 189000),
  ('vibing-musicbox', 'XL', '{1,7}', '00:00', '07:00', 209000),
  ('vibing-musicbox', 'XXL', '{6,7}', '11:00', '18:00', 169000),
  ('vibing-musicbox', 'XXL', '{6,7}', '18:00', '00:00', 229000),
  ('vibing-musicbox', 'XXL', '{1,7}', '00:00', '07:00', 249000),
  -- Man Mát Station-Music Box
  ('man-mat-station-music-box', 'M', '{1,2,3,4}', '07:00', '12:00', 35000),
  ('man-mat-station-music-box', 'M', '{1,2,3,4}', '12:00', '19:00', 55000),
  ('man-mat-station-music-box', 'M', '{1,2,3,4}', '19:00', '07:00', 95000),
  ('man-mat-station-music-box', 'M', '{5,6,7}', '07:00', '12:00', 45000),
  ('man-mat-station-music-box', 'M', '{5,6,7}', '12:00', '19:00', 75000),
  ('man-mat-station-music-box', 'M', '{5,6,7}', '19:00', '07:00', 105000),
  ('man-mat-station-music-box', 'S', '{1,2,3,4}', '07:00', '12:00', 45000),
  ('man-mat-station-music-box', 'S', '{1,2,3,4}', '12:00', '19:00', 75000),
  ('man-mat-station-music-box', 'S', '{1,2,3,4}', '19:00', '07:00', 115000),
  ('man-mat-station-music-box', 'S', '{5,6,7}', '07:00', '12:00', 65000),
  ('man-mat-station-music-box', 'S', '{5,6,7}', '12:00', '19:00', 95000),
  ('man-mat-station-music-box', 'S', '{5,6,7}', '19:00', '07:00', 125000),
  ('man-mat-station-music-box', 'L', '{1,2,3,4}', '07:00', '12:00', 55000),
  ('man-mat-station-music-box', 'L', '{1,2,3,4}', '12:00', '19:00', 95000),
  ('man-mat-station-music-box', 'L', '{1,2,3,4}', '19:00', '07:00', 135000),
  ('man-mat-station-music-box', 'L', '{5,6,7}', '07:00', '12:00', 85000),
  ('man-mat-station-music-box', 'L', '{5,6,7}', '12:00', '19:00', 115000),
  ('man-mat-station-music-box', 'L', '{5,6,7}', '19:00', '07:00', 155000),
  -- Music Box Mỹ Đình
  ('music-box-my-dinh', 'S', '{1,2,3,4,5}', '11:00', '14:00', 15000),
  ('music-box-my-dinh', 'S', '{1,2,3,4,5}', '14:00', '18:00', 30000),
  ('music-box-my-dinh', 'S', '{1,2,3,4,5}', '18:00', '01:00', 60000),
  ('music-box-my-dinh', 'S', '{6,7}', '10:00', '14:00', 30000),
  ('music-box-my-dinh', 'S', '{6,7}', '14:00', '18:00', 60000),
  ('music-box-my-dinh', 'S', '{6,7}', '18:00', '01:00', 90000),
  ('music-box-my-dinh', 'M', '{1,2,3,4,5}', '11:00', '14:00', 27000),
  ('music-box-my-dinh', 'M', '{1,2,3,4,5}', '14:00', '18:00', 48000),
  ('music-box-my-dinh', 'M', '{1,2,3,4,5}', '18:00', '01:00', 90000),
  ('music-box-my-dinh', 'M', '{6,7}', '10:00', '14:00', 48000),
  ('music-box-my-dinh', 'M', '{6,7}', '14:00', '18:00', 69000),
  ('music-box-my-dinh', 'M', '{6,7}', '18:00', '01:00', 125000),
  ('music-box-my-dinh', 'L', '{1,2,3,4,5}', '11:00', '14:00', 32000),
  ('music-box-my-dinh', 'L', '{1,2,3,4,5}', '14:00', '18:00', 58000),
  ('music-box-my-dinh', 'L', '{1,2,3,4,5}', '18:00', '01:00', 125000),
  ('music-box-my-dinh', 'L', '{6,7}', '10:00', '14:00', 58000),
  ('music-box-my-dinh', 'L', '{6,7}', '14:00', '18:00', 79000),
  ('music-box-my-dinh', 'L', '{6,7}', '18:00', '01:00', 145000),
  ('music-box-my-dinh', 'XL', '{1,2,3,4,5}', '11:00', '14:00', 48000),
  ('music-box-my-dinh', 'XL', '{1,2,3,4,5}', '14:00', '18:00', 69000),
  ('music-box-my-dinh', 'XL', '{1,2,3,4,5}', '18:00', '01:00', 145000),
  ('music-box-my-dinh', 'XL', '{6,7}', '10:00', '14:00', 65000),
  ('music-box-my-dinh', 'XL', '{6,7}', '14:00', '18:00', 90000),
  ('music-box-my-dinh', 'XL', '{6,7}', '18:00', '01:00', 165000),
  -- XTeen Musicbox Phùng Khoang
  ('xteen-musicbox-phung-khoang', 'S', '{1,2,3,4,5}', '09:00', '13:00', 25000),
  ('xteen-musicbox-phung-khoang', 'S', '{1,2,3,4,5}', '13:00', '18:00', 39000),
  ('xteen-musicbox-phung-khoang', 'S', '{1,2,3,4,5}', '18:00', '00:00', 99000),
  ('xteen-musicbox-phung-khoang', 'S', '{6,7}', '09:00', '13:00', 39000),
  ('xteen-musicbox-phung-khoang', 'S', '{6,7}', '13:00', '18:00', 69000),
  ('xteen-musicbox-phung-khoang', 'S', '{6,7}', '18:00', '00:00', 119000),
  ('xteen-musicbox-phung-khoang', 'M', '{1,2,3,4,5}', '09:00', '13:00', 35000),
  ('xteen-musicbox-phung-khoang', 'M', '{1,2,3,4,5}', '13:00', '18:00', 49000),
  ('xteen-musicbox-phung-khoang', 'M', '{1,2,3,4,5}', '18:00', '00:00', 119000),
  ('xteen-musicbox-phung-khoang', 'M', '{6,7}', '09:00', '13:00', 49000),
  ('xteen-musicbox-phung-khoang', 'M', '{6,7}', '13:00', '18:00', 79000),
  ('xteen-musicbox-phung-khoang', 'M', '{6,7}', '18:00', '00:00', 139000),
  -- Chúp Chill Doãn Kế Thiện
  ('chup-chill-doan-ke-thien', 'S', '{1,2,3,4,5}', '10:00', '18:00', 59000),
  ('chup-chill-doan-ke-thien', 'S', '{1,2,3,4,5}', '18:00', '05:00', 89000),
  ('chup-chill-doan-ke-thien', 'M', '{1,2,3,4,5}', '10:00', '18:00', 109000),
  ('chup-chill-doan-ke-thien', 'M', '{1,2,3,4,5}', '18:00', '05:00', 159000),
  ('chup-chill-doan-ke-thien', 'L', '{1,2,3,4,5}', '10:00', '18:00', 169000),
  ('chup-chill-doan-ke-thien', 'L', '{1,2,3,4,5}', '18:00', '05:00', 229000),
  -- GEM Music Box
  ('gem-music-box', 'S', '{1,2,3,4,5}', '08:00', '13:00', 29000),
  ('gem-music-box', 'S', '{1,2,3,4,5}', '13:00', '19:00', 59000),
  ('gem-music-box', 'S', '{1,2,3,4,5}', '19:00', '22:00', 99000),
  ('gem-music-box', 'S', '{1,2,3,4,5}', '22:00', '03:00', 109000),
  ('gem-music-box', 'S', '{6,7}', '08:00', '13:00', 49000),
  ('gem-music-box', 'S', '{6,7}', '13:00', '19:00', 69000),
  ('gem-music-box', 'S', '{6,7}', '19:00', '22:00', 109000),
  ('gem-music-box', 'S', '{6,7}', '22:00', '03:00', 119000),
  ('gem-music-box', 'M', '{1,2,3,4,5}', '08:00', '13:00', 49000),
  ('gem-music-box', 'M', '{1,2,3,4,5}', '13:00', '19:00', 79000),
  ('gem-music-box', 'M', '{1,2,3,4,5}', '19:00', '22:00', 129000),
  ('gem-music-box', 'M', '{1,2,3,4,5}', '22:00', '03:00', 159000),
  ('gem-music-box', 'M', '{6,7}', '08:00', '13:00', 69000),
  ('gem-music-box', 'M', '{6,7}', '13:00', '19:00', 89000),
  ('gem-music-box', 'M', '{6,7}', '19:00', '22:00', 139000),
  ('gem-music-box', 'M', '{6,7}', '22:00', '03:00', 169000),
  ('gem-music-box', 'L', '{1,2,3,4,5}', '08:00', '13:00', 69000),
  ('gem-music-box', 'L', '{1,2,3,4,5}', '13:00', '19:00', 99000),
  ('gem-music-box', 'L', '{1,2,3,4,5}', '19:00', '22:00', 169000),
  ('gem-music-box', 'L', '{1,2,3,4,5}', '22:00', '03:00', 189000),
  ('gem-music-box', 'L', '{6,7}', '08:00', '13:00', 99000),
  ('gem-music-box', 'L', '{6,7}', '13:00', '19:00', 109000),
  ('gem-music-box', 'L', '{6,7}', '19:00', '22:00', 179000),
  ('gem-music-box', 'L', '{6,7}', '22:00', '03:00', 199000),
  ('gem-music-box', 'XL', '{1,2,3,4,5}', '08:00', '13:00', 99000),
  ('gem-music-box', 'XL', '{1,2,3,4,5}', '13:00', '19:00', 149000),
  ('gem-music-box', 'XL', '{1,2,3,4,5}', '19:00', '22:00', 239000),
  ('gem-music-box', 'XL', '{1,2,3,4,5}', '22:00', '03:00', 259000),
  ('gem-music-box', 'XL', '{6,7}', '08:00', '13:00', 119000),
  ('gem-music-box', 'XL', '{6,7}', '13:00', '19:00', 159000),
  ('gem-music-box', 'XL', '{6,7}', '19:00', '22:00', 249000),
  ('gem-music-box', 'XL', '{6,7}', '22:00', '03:00', 279000),
  -- Music Box Cầu Diễn
  ('music-box-cau-dien', 'S', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-cau-dien', 'S', '{1,2,3,4,5,6,7}', '17:00', '01:00', 90000),
  ('music-box-cau-dien', 'M', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-cau-dien', 'M', '{1,2,3,4,5,6,7}', '17:00', '01:00', 120000),
  -- Music Box Hà Thành ( Music Box Học Viện Tài Chính)
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'S', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'S', '{1,2,3,4,5,6,7}', '17:00', '01:00', 90000),
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'M', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'M', '{1,2,3,4,5,6,7}', '17:00', '01:00', 120000),
  -- Music Box Hà Đông
  ('music-box-ha-dong', 'S', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-ha-dong', 'S', '{1,2,3,4,5,6,7}', '17:00', '01:00', 90000),
  ('music-box-ha-dong', 'M', '{1,2,3,4,5,6,7}', '12:00', '17:00', 60000),
  ('music-box-ha-dong', 'M', '{1,2,3,4,5,6,7}', '17:00', '01:00', 120000),
  -- Maoo Music Box
  ('maoo-music-box', 'S', '{1,2,3,4,5}', '10:00', '14:00', 29000),
  ('maoo-music-box', 'S', '{1,2,3,4,5}', '14:00', '19:00', 49000),
  ('maoo-music-box', 'S', '{1,2,3,4,5}', '19:00', '22:30', 99000),
  ('maoo-music-box', 'S', '{6,7}', '10:00', '14:00', 39000),
  ('maoo-music-box', 'S', '{6,7}', '14:00', '19:00', 69000),
  ('maoo-music-box', 'S', '{6,7}', '19:00', '22:30', 109000),
  ('maoo-music-box', 'M', '{1,2,3,4,5}', '10:00', '14:00', 49000),
  ('maoo-music-box', 'M', '{1,2,3,4,5}', '14:00', '19:00', 79000),
  ('maoo-music-box', 'M', '{1,2,3,4,5}', '19:00', '22:30', 119000),
  ('maoo-music-box', 'M', '{6,7}', '10:00', '14:00', 69000),
  ('maoo-music-box', 'M', '{6,7}', '14:00', '19:00', 119000),
  ('maoo-music-box', 'M', '{6,7}', '19:00', '22:30', 139000),
  ('maoo-music-box', 'L', '{1,2,3,4,5}', '10:00', '14:00', 79000),
  ('maoo-music-box', 'L', '{1,2,3,4,5}', '14:00', '19:00', 119000),
  ('maoo-music-box', 'L', '{1,2,3,4,5}', '19:00', '22:30', 169000),
  ('maoo-music-box', 'L', '{6,7}', '10:00', '14:00', 109000),
  ('maoo-music-box', 'L', '{6,7}', '14:00', '19:00', 169000),
  ('maoo-music-box', 'L', '{6,7}', '19:00', '22:30', 199000)
) AS t (slug, room, days, s, e, price)
JOIN venues v USING (slug)
JOIN price_lists pl ON pl.venue_id = v.id AND pl.status = 'ACTIVE'
JOIN room_types rt ON rt.venue_id = v.id AND rt.name = t.room;

-- Every venue with a new price list changed
UPDATE venues SET data_version = data_version + 1
WHERE slug IN (
  'music-box-ho-tay', 'ika-music-box', 'lici-music-box-hoang-ngan', 'man-mat-music-box-cau-giay',
  'music-box-xuan-thuy', 'musicbox-68-cau-giay', 'royal-music-box', 'sing-box-hn',
  'chup-chill-music-box-nguyen-chi-thanh', 'music-box-nguyen-van-tuyet', 'sugoi-music-box', 'vox-box-music-box-photobooth',
  'lici-music-box', 'music-box-pho-vong', 'music-box-vu-tong-phan', 'ocean-music-box',
  'tmt-music-box', 'vibing-musicbox', 'man-mat-station-music-box', 'music-box-my-dinh',
  'xteen-musicbox-phung-khoang', 'chup-chill-doan-ke-thien', 'gem-music-box', 'music-box-cau-dien',
  'music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'music-box-ha-dong', 'maoo-music-box'
);

-- Prices in the "Giá theo loại phòng" tab not entered:
--   akang-recording-mai-dich: phòng small/medium không ghi sức chứa
--   musicbox-2: phòng thường/to không ghi sức chứa
--   vip-music-box: phòng Small/Medium/VIP không ghi sức chứa
--   melody-music-box: phòng S/M/L không ghi sức chứa
--   sky-box-recording: giá ưu đãi tháng 11
--   meca-recording: giá tháng khai trương (2024)
--   chup-chill-music-box-tran-dai-nghia: giá lấy từ bài khuyến mãi
--   music-zone-music-box: giá lấy từ bài khuyến mãi
--   on-top-music-box: giá "siêu sale", không rõ đơn vị
--   chill-music-box: bảng giá dự kiến khi quán sắp mở
-- Prices only in the main tab (one price for every room, no room types), not entered:
--   akang-nguyen-khanh-toan, akang-recording-le-thanh-nghi, akang-recording-phung-khoang (weekend only),
--   ising-musicbox, white-music-box, son-ca-musicbox-cau-dien, squid-music-box, music-box-tay-ho
--   "từ 19K/25K/29K/35K" promotions, "30K-125K (tham khảo)" ranges, summer and opening prices are not price lists
