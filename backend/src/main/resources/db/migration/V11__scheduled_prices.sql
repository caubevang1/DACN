-- ACTIVE is the base tariff. Dated overrides take precedence starting at Hanoi midnight.
-- Select at read time, including future bookings. Changing the date needs no scheduler.
ALTER TABLE price_lists DROP CONSTRAINT price_lists_status_check;
ALTER TABLE price_lists ADD CONSTRAINT price_lists_status_check
    CHECK (status IN ('ACTIVE', 'SCHEDULED', 'SUPERSEDED'));
-- Preserve legacy future-dated rows when a venue saves a new base tariff.
UPDATE price_lists SET status = 'SCHEDULED'
WHERE status = 'ACTIVE' AND effective_from > (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date;

CREATE UNIQUE INDEX price_lists_scheduled_day ON price_lists (venue_id, effective_from)
    WHERE status = 'SCHEDULED';

CREATE FUNCTION price_list_on(p_venue bigint, p_day date) RETURNS bigint
    LANGUAGE sql STABLE PARALLEL SAFE STRICT
    RETURN (
        SELECT id FROM price_lists
        WHERE venue_id = p_venue AND status IN ('ACTIVE','SCHEDULED') AND effective_from <= p_day
        ORDER BY effective_from DESC, id DESC LIMIT 1
    );
