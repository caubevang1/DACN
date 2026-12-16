-- One physical room must be free and priced for the entire requested interval.
-- Clip overnight rules to each local date so a scheduled change can take over at midnight.
CREATE FUNCTION available_room_prices(p_venue bigint, p_from timestamp, p_to timestamp,
                                      p_now timestamp, p_people integer, p_min integer, p_max integer)
RETURNS TABLE(price_from integer, price_to integer)
LANGUAGE sql STABLE PARALLEL SAFE AS $$
    WITH days AS (
        SELECT d::date AS day, price_list_on(p_venue, d::date) AS list_id
        FROM generate_series(p_from::date::timestamp, p_to::date::timestamp, interval '1 day') d
    ), slices AS (
        SELECT r.room_type_id, r.price_per_hour,
               tsrange(anchor.day + r.start_time,
                       anchor.day + r.end_time + CASE WHEN r.end_time < r.start_time THEN interval '1 day'
                                                     ELSE interval '0' END)
               * tsrange(d.day, d.day + 1) * tsrange(p_from, p_to) AS span
        FROM days d
        CROSS JOIN LATERAL (VALUES (d.day - 1), (d.day)) AS anchor(day)
        JOIN price_rules r ON r.price_list_id = d.list_id
            AND extract(isodow FROM anchor.day)::smallint = ANY (r.day_group)
        WHERE (p_min IS NULL OR r.price_per_hour >= p_min)
          AND (p_max IS NULL OR r.price_per_hour <= p_max)
    ), priced AS (
        SELECT room_type_id, min(price_per_hour) AS lo, max(price_per_hour) AS hi
        FROM slices WHERE NOT isempty(span)
        GROUP BY room_type_id HAVING range_agg(span) @> tsrange(p_from, p_to)
    )
    SELECT min(p.lo), max(p.hi)
    FROM priced p JOIN room_types rt ON rt.id = p.room_type_id
    WHERE (p_people IS NULL OR rt.max_capacity >= p_people)
      AND EXISTS (
          SELECT 1 FROM rooms rm
          WHERE rm.venue_id = p_venue AND rm.room_type_id = rt.id AND rm.active
            AND NOT EXISTS (
                SELECT 1 FROM bookings b WHERE b.room_id = rm.id
                  AND b.status IN ('PENDING','CONFIRMED')
                  AND (b.status = 'CONFIRMED' OR b.expires_at > p_now AT TIME ZONE 'Asia/Ho_Chi_Minh')
                  AND b.period && tstzrange(p_from AT TIME ZONE 'Asia/Ho_Chi_Minh',
                                           p_to AT TIME ZONE 'Asia/Ho_Chi_Minh', '[)')
            )
      )
    HAVING count(*) > 0
$$;
