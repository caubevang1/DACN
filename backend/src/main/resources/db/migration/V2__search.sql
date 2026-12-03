-- =====================================================================
-- V2: search functions and indexes
--   - accent-insensitive name search (unaccent + pg_trgm)
--   - opening hours: open now, open for a whole window (overnight, 24 hours)
--   - whether a price rule overlaps a time window
-- All inputs are Hanoi local time (timestamp without time zone).
-- =====================================================================

-- unaccent() is only STABLE, so it can't be indexed; wrap it with a fixed dictionary
CREATE FUNCTION immutable_unaccent(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    RETURN public.unaccent('public.unaccent'::regdictionary, $1);

-- match key: no accents, lowercase ("Đậm Sô" -> "dam so")
CREATE FUNCTION search_text(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    RETURN lower(immutable_unaccent($1));

CREATE INDEX venues_name_search_trgm ON venues USING gin (search_text(name) gin_trgm_ops);

-- Whether the venue is open at p_at.
-- A row belongs to its start day: yesterday's overnight row is valid until today's close_time.
-- 00:00 - 00:00 means 24 hours (overnight = true, every time >= 00:00).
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

-- Whether the venue is open for the whole [p_from, p_to) (may cross midnight).
-- Merges adjacent open ranges (range_agg) and checks they cover the window.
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

-- Whether a price rule (days, time window, maybe overnight) overlaps [p_from, p_to).
-- Overnight rules belong to their start day: "Fri 18:00 - 02:00" runs until 02:00 Saturday.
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
