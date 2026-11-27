-- =====================================================================
-- Đo hiệu năng tra cứu (yêu cầu: < 500 ms) trên dữ liệu seed.
-- Các câu dưới đây giống câu SQL backend sinh ra (VenueSearchRepository), thay tham số bằng giá trị mẫu.
--
-- Chạy:  docker compose exec -T db psql -U musicbox -d musicbox < database/perf/search_explain.sql
-- Kết quả đã đo: xem database/README.md, mục "Hiệu năng tra cứu".
-- =====================================================================
\timing on
ANALYZE venues; ANALYZE opening_hours; ANALYZE price_lists; ANALYZE price_rules; ANALYZE room_types; ANALYZE events;

-- 1. Tìm quán gần (3 km quanh Cầu Giấy), sắp theo khoảng cách
\echo '== 1. Tim gan 3 km'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT v.id, v.slug, v.name,
       round(ST_Distance(v.location, ST_SetSRID(ST_MakePoint(105.7826, 21.0309), 4326)::geography))::int AS distance_m,
       p.price_from, p.price_to, apl.confirmed_at,
       venue_open_at(v.id, timestamp '2026-12-11 20:00') AS open_now,
       EXISTS (SELECT 1 FROM events e WHERE e.venue_id = v.id
               AND e.start_date <= date '2026-12-11' AND e.end_date >= date '2026-12-11') AS has_event
FROM venues v
LEFT JOIN chains c ON c.id = v.chain_id
LEFT JOIN price_lists apl ON apl.venue_id = v.id AND apl.status = 'ACTIVE'
LEFT JOIN LATERAL (SELECT min(r.price_per_hour) AS price_from, max(r.price_per_hour) AS price_to
                   FROM price_rules r JOIN room_types rt ON rt.id = r.room_type_id
                   WHERE r.price_list_id = apl.id) p ON true
WHERE v.status = 'ACTIVE'
  AND ST_DWithin(v.location, ST_SetSRID(ST_MakePoint(105.7826, 21.0309), 4326)::geography, 3000)
ORDER BY distance_m, v.id
LIMIT 50;

-- 2. Tìm theo tên không dấu
\echo '== 2. Tim ten khong dau "man mat"'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT v.id, v.slug, word_similarity(search_text('man mat'), search_text(v.name)) AS relevance
FROM venues v
WHERE v.status = 'ACTIVE'
  AND (search_text(v.name) LIKE '%' || search_text('man mat') || '%'
       OR search_text('man mat') <% search_text(v.name)
       OR search_text(coalesce(v.address_norm, v.address_raw, '')) LIKE '%' || search_text('man mat') || '%')
ORDER BY relevance DESC, v.name, v.id
LIMIT 50;

-- 3. Lọc 5 người, giá <= 120k, tối thứ 6 19:00 - 23:00 (quán phải mở suốt khung giờ)
\echo '== 3. Loc so nguoi + gia + khung gio'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT v.id, v.slug, p.price_from
FROM venues v
LEFT JOIN price_lists apl ON apl.venue_id = v.id AND apl.status = 'ACTIVE'
LEFT JOIN LATERAL (SELECT min(r.price_per_hour) AS price_from
                   FROM price_rules r JOIN room_types rt ON rt.id = r.room_type_id
                   WHERE r.price_list_id = apl.id AND rt.max_capacity >= 5
                     AND price_rule_overlaps(r.day_group, r.start_time, r.end_time,
                                             timestamp '2026-12-11 19:00', timestamp '2026-12-11 23:00')) p ON true
WHERE v.status = 'ACTIVE'
  AND venue_open_during(v.id, timestamp '2026-12-11 19:00', timestamp '2026-12-11 23:00')
  AND EXISTS (SELECT 1 FROM price_lists pl
              JOIN price_rules r ON r.price_list_id = pl.id
              JOIN room_types rt ON rt.id = r.room_type_id
              WHERE pl.venue_id = v.id AND pl.status = 'ACTIVE' AND rt.max_capacity >= 5
                AND price_rule_overlaps(r.day_group, r.start_time, r.end_time,
                                        timestamp '2026-12-11 19:00', timestamp '2026-12-11 23:00')
                AND r.price_per_hour <= 120000)
ORDER BY p.price_from NULLS LAST, v.name
LIMIT 50;

-- 4. Quán đang mở lúc 01:00 sáng (giờ qua đêm)
\echo '== 4. Dang mo luc 01:00'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT v.id FROM venues v
WHERE v.status = 'ACTIVE' AND venue_open_at(v.id, timestamp '2026-12-11 01:00');

-- 5. Trang chi tiết: quán theo slug + bảng giá đang hiệu lực
\echo '== 5. Chi tiet quan'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT v.id, pl.id AS price_list_id, r.price_per_hour
FROM venues v
LEFT JOIN price_lists pl ON pl.venue_id = v.id AND pl.status = 'ACTIVE'
LEFT JOIN price_rules r ON r.price_list_id = pl.id
WHERE v.slug = 'lici-music-box';
