-- =====================================================================
-- Music box lookup and booking system: initial schema (Flyway V1)
-- PostgreSQL 16 + PostGIS 3, 19 tables.
--
-- Groups: accounts, official data, sources, owner verification,
-- bookings, AI pipeline, notifications, operations.
--
-- Roles musicbox_api and musicbox_worker must exist first (deploy/db/00_roles.sh).
-- Change the schema only in later migrations (V2__...), never in V1.
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS postgis;     -- geography type, nearby search
CREATE EXTENSION IF NOT EXISTS btree_gist;  -- exclusion constraints with "=" columns
CREATE EXTENSION IF NOT EXISTS pg_trgm;     -- fuzzy name search
CREATE EXTENSION IF NOT EXISTS unaccent;    -- accent-insensitive search

-- ---------------------------------------------------------------------
-- 1. Accounts
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id                       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email                    text        NOT NULL,
    password_hash            text        NOT NULL,                 -- bcrypt
    display_name             text        NOT NULL,
    phone                    text,
    role                     text        NOT NULL DEFAULT 'USER'
                             CHECK (role IN ('USER', 'ADMIN')),    -- owner = owns >= 1 venue
    telegram_chat_id         bigint UNIQUE,                        -- null until the bot is linked
    telegram_link_code       text UNIQUE,                          -- one-time code in t.me/<bot>?start=<code>
    telegram_link_expires_at timestamptz,
    created_at               timestamptz NOT NULL DEFAULT now(),
    CHECK ((telegram_link_code IS NULL) = (telegram_link_expires_at IS NULL))
);
CREATE UNIQUE INDEX users_email_uq ON users (lower(email));

CREATE TABLE refresh_tokens (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  text        NOT NULL UNIQUE,               -- hash only, never the raw token
    device      text,
    expires_at  timestamptz NOT NULL,
    revoked_at  timestamptz,                               -- logout on this device
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);

-- ---------------------------------------------------------------------
-- 2. Official data
-- ---------------------------------------------------------------------
CREATE TABLE chains (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            text NOT NULL,
    normalized_name text NOT NULL UNIQUE,
    slug            text NOT NULL UNIQUE                              -- URL /chains/<slug>
);

CREATE TABLE venues (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    chain_id            bigint REFERENCES chains (id) ON DELETE SET NULL,
    owner_id            bigint REFERENCES users (id) ON DELETE SET NULL,   -- null until claimed
    name                text   NOT NULL,
    slug                text   NOT NULL UNIQUE,                            -- URL /venues/<slug> (SSR)
    address_raw         text,
    address_norm        text,
    ward                text,                                              -- ward name, for area filters
    ward_code           text,                                              -- ward code after the 2025 reorganization
    location            geography(Point, 4326),
    phone               text,
    status              text   NOT NULL DEFAULT 'ACTIVE'
                        CHECK (status IN ('ACTIVE', 'CLOSED', 'HIDDEN', 'MERGED')),
    merged_into_id      bigint REFERENCES venues (id),                     -- set when merging duplicates
    min_booking_minutes smallint NOT NULL DEFAULT 60
                        CHECK (min_booking_minutes > 0 AND min_booking_minutes % 30 = 0),
    data_version        int    NOT NULL DEFAULT 1,                         -- bumped on every venue data change
    created_at          timestamptz NOT NULL DEFAULT now(),
    CHECK ((status = 'MERGED') = (merged_into_id IS NOT NULL)),
    CHECK (merged_into_id IS DISTINCT FROM id)
);
CREATE INDEX venues_location_gist ON venues USING gist (location);
CREATE INDEX venues_name_trgm     ON venues USING gin (name gin_trgm_ops);
CREATE INDEX venues_owner_idx     ON venues (owner_id);
CREATE INDEX venues_chain_idx     ON venues (chain_id);

-- close_time <= open_time means overnight (e.g. 18h -> 2h); open = close = 00:00 means 24 hours
CREATE TABLE opening_hours (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id   bigint   NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    weekday    smallint NOT NULL CHECK (weekday BETWEEN 1 AND 7),     -- 1 = Monday ... 7 = Sunday
    open_time  time     NOT NULL,
    close_time time     NOT NULL,
    overnight  boolean  GENERATED ALWAYS AS (close_time <= open_time) STORED,
    UNIQUE (venue_id, weekday, open_time)
);

CREATE TABLE room_types (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id     bigint   NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    name         text     NOT NULL,                                   -- Couple box, Family box...
    min_capacity smallint NOT NULL CHECK (min_capacity >= 1),
    max_capacity smallint NOT NULL,
    CHECK (max_capacity >= min_capacity),
    UNIQUE (venue_id, name)
);

-- ---------------------------------------------------------------------
-- 3. Sources and collection
-- ---------------------------------------------------------------------
CREATE TABLE sources (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id         bigint REFERENCES venues (id) ON DELETE SET NULL,
    kind             text   NOT NULL
                     CHECK (kind IN ('POST', 'IMAGE', 'GOOGLE_MAPS', 'OWNER', 'ADMIN')),
    channel          text   NOT NULL
                     CHECK (channel IN ('APIFY', 'GRAPH_API', 'OWNER_SUBMIT', 'ADMIN_UPLOAD')),
    external_post_id text UNIQUE,                                     -- original post id, null for pasted posts
    url              text,
    file_key         text,                                            -- file key in S3
    content_text     text,
    posted_at        timestamptz,
    collected_at     timestamptz NOT NULL DEFAULT now(),
    result           text CHECK (result IN ('CHANGED', 'NO_NEW_INFO', 'IRRELEVANT'))
);
CREATE INDEX sources_venue_idx ON sources (venue_id, posted_at DESC);

CREATE TABLE venue_pages (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id         bigint  NOT NULL UNIQUE REFERENCES venues (id) ON DELETE CASCADE,
    page_url         text    NOT NULL,
    page_id          text UNIQUE,
    connected        boolean NOT NULL DEFAULT false,                  -- connected via Graph API
    access_token_enc bytea,                                           -- encrypted page token
    last_post_at     timestamptz,                                     -- last collection checkpoint
    CHECK (NOT connected OR access_token_enc IS NOT NULL)
);

CREATE TABLE price_lists (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id       bigint NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    source_id      bigint REFERENCES sources (id),
    origin         text   NOT NULL
                   CHECK (origin IN ('AI', 'OWNER', 'OWNER_CONFIRMED', 'ADMIN')),
    status         text   NOT NULL DEFAULT 'ACTIVE'
                   CHECK (status IN ('ACTIVE', 'SUPERSEDED')),
    effective_from date   NOT NULL DEFAULT current_date,
    confirmed_at   date   NOT NULL,                                   -- confirmation date shown to users
    created_at     timestamptz NOT NULL DEFAULT now()
);
-- one active price list per venue; old ones become SUPERSEDED, never deleted
CREATE UNIQUE INDEX price_lists_one_active ON price_lists (venue_id) WHERE status = 'ACTIVE';

CREATE TABLE price_rules (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    price_list_id  bigint     NOT NULL REFERENCES price_lists (id) ON DELETE CASCADE,
    room_type_id   bigint     NOT NULL REFERENCES room_types (id),
    day_group      smallint[] NOT NULL,                                -- {1,2,3,4} = Monday - Thursday
    start_time     time       NOT NULL,
    end_time       time       NOT NULL,                                -- before start_time means past midnight
    price_per_hour integer    NOT NULL CHECK (price_per_hour > 0),     -- VND
    unit_guessed   boolean    NOT NULL DEFAULT false,                  -- image only said "30K"
    CHECK (cardinality(day_group) > 0 AND day_group <@ ARRAY[1,2,3,4,5,6,7]::smallint[]),
    CHECK (start_time <> end_time)
);
CREATE INDEX price_rules_list_idx ON price_rules (price_list_id);

CREATE TABLE events (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id    bigint  NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    source_id   bigint  REFERENCES sources (id),
    type        text    NOT NULL
                CHECK (type IN ('PROMOTION', 'TEMP_CLOSED', 'HOURS_CHANGE', 'OPENING', 'OTHER')),
    title       text    NOT NULL,
    conditions  text,
    start_date  date    NOT NULL,
    end_date    date    NOT NULL,                                      -- event auto-hides after this date
    end_guessed boolean NOT NULL DEFAULT false,                        -- post gave no end date
    CHECK (end_date >= start_date)
);
CREATE INDEX events_venue_active_idx ON events (venue_id, end_date);

-- ---------------------------------------------------------------------
-- 4. Owner verification
-- ---------------------------------------------------------------------
CREATE TABLE owner_claims (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id     bigint NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    user_id      bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    evidence_key text   NOT NULL,                                     -- document file in S3
    status       text   NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reviewer_id  bigint REFERENCES users (id),
    reviewed_at  timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now()
);
-- one pending claim per user per venue
CREATE UNIQUE INDEX owner_claims_one_pending ON owner_claims (venue_id, user_id) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------
-- 5. Bookings
-- ---------------------------------------------------------------------
CREATE TABLE rooms (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id     bigint  NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    room_type_id bigint  NOT NULL REFERENCES room_types (id),
    name         text    NOT NULL,
    active       boolean NOT NULL DEFAULT true,
    UNIQUE (venue_id, name)
);

CREATE TABLE bookings (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    room_id       bigint    NOT NULL REFERENCES rooms (id),
    user_id       bigint    REFERENCES users (id),                    -- null for walk-ins and blocked slots
    kind          text      NOT NULL CHECK (kind IN ('ONLINE', 'WALK_IN', 'BLOCK')),
    period        tstzrange NOT NULL,                                 -- [start, end)
    status        text      NOT NULL DEFAULT 'PENDING'
                  CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED')),
    cancel_reason text      CHECK (cancel_reason IN
                  ('CUSTOMER_CANCELLED', 'OWNER_REJECTED', 'OWNER_CANCELLED', 'EXPIRED')),
    expires_at    timestamptz,                                        -- 15-minute hold
    price_total   integer   CHECK (price_total >= 0),
    price_detail  jsonb,                                              -- per-segment prices when spanning two price windows
    price_list_id bigint    REFERENCES price_lists (id),
    contact_phone text,
    created_at    timestamptz NOT NULL DEFAULT now(),

    CHECK ((kind = 'ONLINE') = (user_id IS NOT NULL)),
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK (status <> 'PENDING' OR expires_at IS NOT NULL),
    CHECK (NOT isempty(period) AND lower_inc(period) AND NOT upper_inc(period)),
    -- 30-minute grid
    CHECK (extract(epoch FROM lower(period))::bigint % 1800 = 0
       AND extract(epoch FROM upper(period))::bigint % 1800 = 0),
    -- no double booking: only bookings still holding the slot are compared
    CONSTRAINT bookings_no_overlap
        EXCLUDE USING gist (room_id WITH =, period WITH &&)
        WHERE (status IN ('PENDING', 'CONFIRMED'))
);
CREATE INDEX bookings_user_idx    ON bookings (user_id, created_at DESC);
CREATE INDEX bookings_pending_idx ON bookings (expires_at) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------
-- 6. AI pipeline (before notifications, which reference proposals)
-- ---------------------------------------------------------------------
CREATE TABLE jobs (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type         text     NOT NULL,                                   -- extract_price, read_post, geocode, crawl, send_notification...
    payload      jsonb    NOT NULL DEFAULT '{}',
    status       text     NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED')),
    attempts     smallint NOT NULL DEFAULT 0,
    run_at       timestamptz NOT NULL DEFAULT now(),
    locked_until timestamptz,                                         -- reclaimed if the worker dies
    last_error   text,
    dedup_key    text UNIQUE,                                         -- vd crawl:12:2026-12-09:1
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX jobs_ready_idx ON jobs (run_at) WHERE status IN ('PENDING', 'RUNNING');

-- wake the worker on new jobs (worker LISTENs on jobs, with a 15 s fallback poll)
CREATE FUNCTION jobs_notify() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM pg_notify('jobs', NEW.type);
    RETURN NULL;
END $$;
CREATE TRIGGER jobs_notify_insert AFTER INSERT ON jobs
    FOR EACH ROW EXECUTE FUNCTION jobs_notify();

CREATE TABLE proposals (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id         bigint REFERENCES jobs (id) ON DELETE SET NULL,
    source_id      bigint REFERENCES sources (id),
    venue_id       bigint REFERENCES venues (id) ON DELETE CASCADE,
    target_type    text   NOT NULL,                                   -- PRICE_LIST, EVENT, ADDRESS, MERGE, CHAIN, OPENING_HOURS
    target_id      bigint,                                            -- changed row, null when creating
    content        jsonb  NOT NULL,
    confidence     real   CHECK (confidence BETWEEN 0 AND 1),
    model          text   NOT NULL,
    prompt_version text   NOT NULL,
    input_hash     text   NOT NULL,
    base_version   int,                                               -- venues.data_version at comparison time
    status         text   NOT NULL DEFAULT 'PENDING'
                   CHECK (status IN ('PENDING', 'AWAITING_OWNER', 'APPROVED', 'REJECTED')),
    review_note    text,                                              -- rejection reason, e.g. the 30-day rule
    reviewer_id    bigint REFERENCES users (id),                      -- admin or owner
    reviewed_at    timestamptz,
    created_at     timestamptz NOT NULL DEFAULT now(),
    CHECK ((status IN ('APPROVED', 'REJECTED')) = (reviewer_id IS NOT NULL))
);
-- rerunning a job creates no duplicate proposals
CREATE UNIQUE INDEX proposals_dedup ON proposals (target_type, input_hash, prompt_version);
CREATE INDEX proposals_queue_idx ON proposals (status, confidence DESC) WHERE status IN ('PENDING', 'AWAITING_OWNER');

-- ---------------------------------------------------------------------
-- 7. Notifications
-- ---------------------------------------------------------------------
CREATE TABLE notifications (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type           text   NOT NULL
                   CHECK (type IN ('NEW_BOOKING', 'BOOKING_REMINDER', 'BOOKING_CONFIRMED',
                                   'BOOKING_CANCELLED', 'CHANGES_TO_CONFIRM', 'OTHER')),
    content        text   NOT NULL,
    booking_id     bigint REFERENCES bookings (id) ON DELETE CASCADE,
    proposal_id    bigint REFERENCES proposals (id) ON DELETE CASCADE,
    channel_status jsonb  NOT NULL DEFAULT '{}',                      -- {"push":"SENT","telegram":"FAILED"}
    read_at        timestamptz,
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX notifications_user_idx ON notifications (user_id, created_at DESC);

CREATE TABLE push_subscriptions (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    endpoint   text   NOT NULL UNIQUE,
    p256dh     text   NOT NULL,
    auth       text   NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
-- 8. Operations
-- ---------------------------------------------------------------------
CREATE TABLE audit_log (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id    bigint REFERENCES users (id),
    action      text   NOT NULL,
    entity_type text   NOT NULL,
    entity_id   bigint,
    before      jsonb,
    after       jsonb,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_entity_idx ON audit_log (entity_type, entity_id, created_at DESC);

-- ---------------------------------------------------------------------
-- 9. Permissions: the worker cannot write official data, AI output always needs review
-- ---------------------------------------------------------------------
GRANT USAGE ON SCHEMA public TO musicbox_api, musicbox_worker;

-- API server: reads/writes all business data, the only place proposals are reviewed
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO musicbox_api;
-- tables from later migrations are granted to the API server automatically
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO musicbox_api;

-- Worker: reads what it needs for comparison, writes only sources, proposals, jobs, notifications
GRANT SELECT ON users, venues, chains, room_types, price_lists, price_rules, events,
                opening_hours, sources, venue_pages, push_subscriptions, rooms, bookings,
                jobs, proposals, notifications TO musicbox_worker;
GRANT INSERT ON sources, proposals, notifications TO musicbox_worker;
GRANT INSERT, UPDATE ON jobs TO musicbox_worker;
-- source processing result: CHANGED / NO_NEW_INFO / IRRELEVANT
GRANT UPDATE (result) ON sources TO musicbox_worker;
-- move AWAITING_OWNER proposals older than 7 days to PENDING; the worker cannot write reviewer_id,
-- so the CHECK on proposals blocks any self-approval
GRANT UPDATE (status) ON proposals TO musicbox_worker;
GRANT UPDATE (channel_status) ON notifications TO musicbox_worker;
GRANT UPDATE (last_post_at) ON venue_pages TO musicbox_worker;
-- scheduled jobs: cancel expired holds, complete past bookings
GRANT UPDATE (status, cancel_reason) ON bookings TO musicbox_worker;
