-- =====================================================================
-- V3: venue owners
--   - claim message and rejection reason
--   - one-time reminder for proposals awaiting the owner
--   - requests to take down information
--   - notification link
-- =====================================================================

ALTER TABLE owner_claims
    ADD COLUMN message     text CHECK (length(message) <= 1000),          -- claimant's note to the admin
    ADD COLUMN review_note text;                                          -- rejection reason

-- set when the 3-day reminder was sent (sent once)
ALTER TABLE proposals ADD COLUMN reminded_at timestamptz;

-- frontend path the notification opens, e.g. /owner/venues/12/confirm
ALTER TABLE notifications ADD COLUMN link text;

CREATE TABLE removal_requests (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id     bigint NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    user_id      bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    scope        text   NOT NULL CHECK (scope IN ('VENUE', 'PRICE_LIST', 'EVENTS', 'OTHER')),
    reason       text   NOT NULL CHECK (length(reason) BETWEEN 1 AND 2000),
    evidence_key text,                                                    -- required unless sent by the owner
    status       text   NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'DONE', 'REJECTED')),
    reviewer_id  bigint REFERENCES users (id),
    review_note  text,
    reviewed_at  timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    CHECK ((status = 'PENDING') = (reviewer_id IS NULL))
);
-- one pending request per user per venue
CREATE UNIQUE INDEX removal_requests_one_pending ON removal_requests (venue_id, user_id) WHERE status = 'PENDING';

-- worker: mark the reminder as sent
GRANT UPDATE (reminded_at) ON proposals TO musicbox_worker;
