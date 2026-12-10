-- Guest features: saved venues, group size and cancel note on bookings, password reset links,
-- Telegram username, opening-hour helpers for search results.

-- venues a user saved with the heart button
CREATE TABLE saved_venues (
    user_id    bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    venue_id   bigint      NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, venue_id)
);
CREATE INDEX saved_venues_user_idx ON saved_venues (user_id, created_at DESC);

-- group size given when booking (shown to the owner); the customer's optional reason when cancelling
ALTER TABLE bookings ADD COLUMN party_size smallint CHECK (party_size BETWEEN 1 AND 50);
ALTER TABLE bookings ADD COLUMN cancel_note text CHECK (char_length(cancel_note) <= 200);

-- "last changed 3 months ago"; the Telegram @username, read by the worker when the bot is linked
ALTER TABLE users ADD COLUMN password_changed_at timestamptz;
ALTER TABLE users ADD COLUMN telegram_username text;
GRANT UPDATE (telegram_username) ON users TO musicbox_worker;

-- one-time password reset links. The worker creates the token and emails it, so the raw token is never stored
-- (not even in jobs.payload, which admins can read).
CREATE TABLE password_resets (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash text        NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX password_resets_user_idx ON password_resets (user_id);
GRANT INSERT ON password_resets TO musicbox_worker;


-- customer notices kept in the app only: request waiting for the venue, booking completed
ALTER TABLE notifications DROP CONSTRAINT notifications_type_check;
ALTER TABLE notifications ADD CONSTRAINT notifications_type_check
    CHECK (type IN ('NEW_BOOKING', 'BOOKING_REMINDER', 'BOOKING_CONFIRMED', 'BOOKING_CANCELLED',
                    'BOOKING_PENDING', 'BOOKING_COMPLETED', 'CHANGES_TO_CONFIRM', 'OTHER'));

-- Close time of the opening range that holds p_at ("open until 02:00"); null when closed or open 24 hours.
-- Same rule as venue_open_at: an overnight row belongs to its start day.
CREATE FUNCTION venue_closes_at(p_venue bigint, p_at timestamp) RETURNS time
    LANGUAGE sql STABLE PARALLEL SAFE
    RETURN (
        SELECT h.close_time
        FROM opening_hours h
        WHERE h.venue_id = p_venue
          AND h.open_time <> h.close_time
          AND (   (h.weekday = extract(isodow FROM p_at)
                   AND p_at::time >= h.open_time
                   AND (h.overnight OR p_at::time < h.close_time))
               OR (h.overnight
                   AND h.weekday = extract(isodow FROM p_at - interval '1 day')
                   AND p_at::time < h.close_time))
        ORDER BY h.overnight DESC, h.close_time DESC
        LIMIT 1
    );

-- Next opening after p_at within a week ("opens at 14:00"); null when the venue has no hours.
CREATE FUNCTION venue_next_open(p_venue bigint, p_at timestamp) RETURNS timestamp
    LANGUAGE sql STABLE PARALLEL SAFE
    RETURN (
        SELECT min(d.day + h.open_time)
        FROM (SELECT g::date AS day
              FROM generate_series(p_at::date, p_at::date + 7, interval '1 day') AS g) d
        JOIN opening_hours h ON h.venue_id = p_venue AND h.weekday = extract(isodow FROM d.day)
        WHERE d.day + h.open_time > p_at
    );
