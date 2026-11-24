-- =====================================================================
-- V2: hàm và chỉ mục phục vụ tra cứu quán
--   - tìm theo tên không dấu (unaccent + pg_trgm)
--   - giờ mở cửa: đang mở, mở suốt một khung giờ (xét qua nửa đêm, mở 24 giờ)
--   - khung giá có giao với một khung giờ không
-- Mọi thời điểm truyền vào là giờ địa phương Hà Nội (timestamp không múi giờ).
-- =====================================================================

-- unaccent() chỉ là STABLE nên không dùng được trong chỉ mục; bọc lại với từ điển cố định
CREATE FUNCTION immutable_unaccent(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    RETURN public.unaccent('public.unaccent'::regdictionary, $1);

-- chuỗi dùng để so khớp: bỏ dấu, chữ thường ("Đậm Sô" -> "dam so")
CREATE FUNCTION search_text(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    RETURN lower(immutable_unaccent($1));

CREATE INDEX venues_name_search_trgm ON venues USING gin (search_text(name) gin_trgm_ops);

-- Quán có mở tại thời điểm p_at không.
-- Một dòng giờ mở cửa thuộc ngày bắt đầu của nó: dòng qua đêm của hôm trước còn hiệu lực tới close_time hôm nay.
-- 00:00 - 00:00 là mở 24 giờ (overnight = true, mọi giờ đều >= 00:00).
CREATE FUNCTION venue_open_at(p_venue bigint, p_at timestamp) RETURNS boolean
    LANGUAGE sql STABLE PARALLEL SAFE
    RETURN EXISTS (
        SELECT 1
        FROM opening_hours h
        WHERE h.venue_id = p_venue
          AND (   (h.weekday = extract(isodow FROM p_at)
                   AND p_at::time >= h.open_time
                   AND (h.overnight OR p_at::time < h.close_time))
               OR (h.overnight
                   AND h.weekday = extract(isodow FROM p_at - interval '1 day')
                   AND p_at::time < h.close_time))
    );

-- Quán có mở suốt khoảng [p_from, p_to) không (khoảng có thể vắt qua nửa đêm).
-- Gộp các khoảng mở cửa liền nhau (range_agg) rồi kiểm tra có bao trọn khoảng cần tìm.
CREATE FUNCTION venue_open_during(p_venue bigint, p_from timestamp, p_to timestamp) RETURNS boolean
    LANGUAGE sql STABLE PARALLEL SAFE
    RETURN (
        SELECT coalesce(
                   range_agg(tsrange(d.day + h.open_time,
                                     d.day + h.close_time
                                         + CASE WHEN h.overnight THEN interval '1 day' ELSE interval '0' END))
                       @> tsrange(p_from, p_to),
                   false)
        FROM (SELECT g::date AS day
              FROM generate_series(p_from::date - 1, p_to::date, interval '1 day') AS g) d
        JOIN opening_hours h ON h.venue_id = p_venue AND h.weekday = extract(isodow FROM d.day)
    );

-- Một quy tắc giá (nhóm ngày, khung giờ, có thể qua nửa đêm) có giao với khoảng [p_from, p_to) không.
-- Quy tắc qua đêm thuộc ngày bắt đầu: "thứ 6, 18:00 - 02:00" kéo dài tới 02:00 sáng thứ 7.
CREATE FUNCTION price_rule_overlaps(p_days smallint[], p_start time, p_end time,
                                    p_from timestamp, p_to timestamp) RETURNS boolean
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
    RETURN EXISTS (
        SELECT 1
        FROM generate_series(p_from::date - 1, p_to::date, interval '1 day') AS g
        WHERE extract(isodow FROM g)::smallint = ANY (p_days)
          AND tsrange(g::date + p_start,
                      g::date + p_end + CASE WHEN p_end <= p_start THEN interval '1 day' ELSE interval '0' END)
              && tsrange(p_from, p_to)
    );
