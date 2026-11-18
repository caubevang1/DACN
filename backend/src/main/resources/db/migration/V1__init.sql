-- =====================================================================
-- Hệ thống tra cứu và đặt lịch music box - lược đồ ban đầu (Flyway V1)
-- PostgreSQL 16 + PostGIS 3. 19 bảng.
--
-- Nhóm: tài khoản, dữ liệu chính thức, nguồn và thu thập, xác minh chủ quán,
-- đặt lịch, pipeline AI, thông báo, vận hành.
--
-- Hai role musicbox_api và musicbox_worker phải tồn tại trước khi chạy
-- (tạo bằng deploy/db/00_roles.sh). Từ đây chỉ đổi lược đồ bằng V2__..., không sửa V1.
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS postgis;     -- kiểu geography, tìm quán gần
CREATE EXTENSION IF NOT EXISTS btree_gist;  -- ràng buộc loại trừ có cột "="
CREATE EXTENSION IF NOT EXISTS pg_trgm;     -- tìm gần đúng theo tên
CREATE EXTENSION IF NOT EXISTS unaccent;    -- tìm không dấu

-- ---------------------------------------------------------------------
-- 1. Tài khoản
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id                       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email                    text        NOT NULL,
    password_hash            text        NOT NULL,                 -- bcrypt
    display_name             text        NOT NULL,
    phone                    text,
    role                     text        NOT NULL DEFAULT 'USER'
                             CHECK (role IN ('USER', 'ADMIN')),    -- chủ quán = sở hữu >= 1 quán
    telegram_chat_id         bigint UNIQUE,                        -- null nếu chưa liên kết bot
    telegram_link_code       text UNIQUE,                          -- mã một lần trong t.me/<bot>?start=<mã>
    telegram_link_expires_at timestamptz,
    created_at               timestamptz NOT NULL DEFAULT now(),
    CHECK ((telegram_link_code IS NULL) = (telegram_link_expires_at IS NULL))
);
CREATE UNIQUE INDEX users_email_uq ON users (lower(email));

CREATE TABLE refresh_tokens (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     bigint      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  text        NOT NULL UNIQUE,               -- chỉ lưu hash, không lưu token gốc
    device      text,
    expires_at  timestamptz NOT NULL,
    revoked_at  timestamptz,                               -- đăng xuất trên thiết bị này
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);

-- ---------------------------------------------------------------------
-- 2. Dữ liệu chính thức
-- ---------------------------------------------------------------------
CREATE TABLE chains (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            text NOT NULL,
    normalized_name text NOT NULL UNIQUE,
    slug            text NOT NULL UNIQUE                              -- đường dẫn /chains/<slug>
);

CREATE TABLE venues (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    chain_id            bigint REFERENCES chains (id) ON DELETE SET NULL,
    owner_id            bigint REFERENCES users (id) ON DELETE SET NULL,   -- null nếu chưa có chủ nhận
    name                text   NOT NULL,
    slug                text   NOT NULL UNIQUE,                            -- đường dẫn /venues/<slug> (SSR)
    address_raw         text,
    address_norm        text,
    ward                text,                                              -- tên phường/xã, dùng để lọc theo khu vực
    ward_code           text,                                              -- mã phường sau sắp xếp 2025
    location            geography(Point, 4326),
    phone               text,
    status              text   NOT NULL DEFAULT 'ACTIVE'
                        CHECK (status IN ('ACTIVE', 'CLOSED', 'HIDDEN', 'MERGED')),
    merged_into_id      bigint REFERENCES venues (id),                     -- khi gộp quán trùng
    min_booking_minutes smallint NOT NULL DEFAULT 60
                        CHECK (min_booking_minutes > 0 AND min_booking_minutes % 30 = 0),
    data_version        int    NOT NULL DEFAULT 1,                         -- tăng mỗi lần dữ liệu quán đổi
    created_at          timestamptz NOT NULL DEFAULT now(),
    CHECK ((status = 'MERGED') = (merged_into_id IS NOT NULL)),
    CHECK (merged_into_id IS DISTINCT FROM id)
);
CREATE INDEX venues_location_gist ON venues USING gist (location);
CREATE INDEX venues_name_trgm     ON venues USING gin (name gin_trgm_ops);
CREATE INDEX venues_owner_idx     ON venues (owner_id);
CREATE INDEX venues_chain_idx     ON venues (chain_id);

-- close_time <= open_time nghĩa là qua đêm (vd 18h -> 2h); open = close = 00:00 nghĩa là mở 24 giờ
CREATE TABLE opening_hours (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id   bigint   NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    weekday    smallint NOT NULL CHECK (weekday BETWEEN 1 AND 7),     -- 1 = thứ 2 ... 7 = chủ nhật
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
-- 3. Nguồn và thu thập
-- ---------------------------------------------------------------------
CREATE TABLE sources (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id         bigint REFERENCES venues (id) ON DELETE SET NULL,
    kind             text   NOT NULL
                     CHECK (kind IN ('POST', 'IMAGE', 'GOOGLE_MAPS', 'OWNER', 'ADMIN')),
    channel          text   NOT NULL
                     CHECK (channel IN ('APIFY', 'GRAPH_API', 'OWNER_SUBMIT', 'ADMIN_UPLOAD')),
    external_post_id text UNIQUE,                                     -- mã bài viết gốc, null với bài dán tay
    url              text,
    file_key         text,                                            -- khóa tệp trong MinIO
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
    connected        boolean NOT NULL DEFAULT false,                  -- đã kết nối Graph API
    access_token_enc bytea,                                           -- page token đã mã hóa
    last_post_at     timestamptz,                                     -- mốc lần thu thập trước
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
    confirmed_at   date   NOT NULL,                                   -- ngày xác nhận hiển thị cho người dùng
    created_at     timestamptz NOT NULL DEFAULT now()
);
-- mỗi quán chỉ có một bảng giá đang hiệu lực; bảng cũ chuyển SUPERSEDED, không xóa
CREATE UNIQUE INDEX price_lists_one_active ON price_lists (venue_id) WHERE status = 'ACTIVE';

CREATE TABLE price_rules (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    price_list_id  bigint     NOT NULL REFERENCES price_lists (id) ON DELETE CASCADE,
    room_type_id   bigint     NOT NULL REFERENCES room_types (id),
    day_group      smallint[] NOT NULL,                                -- {1,2,3,4} = thứ 2 - thứ 5
    start_time     time       NOT NULL,
    end_time       time       NOT NULL,                                -- nhỏ hơn start_time nghĩa là qua nửa đêm
    price_per_hour integer    NOT NULL CHECK (price_per_hour > 0),     -- đồng
    unit_guessed   boolean    NOT NULL DEFAULT false,                  -- ảnh chỉ ghi "30K"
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
    end_date    date    NOT NULL,                                      -- sau ngày này sự kiện tự ẩn
    end_guessed boolean NOT NULL DEFAULT false,                        -- bài không ghi ngày kết thúc
    CHECK (end_date >= start_date)
);
CREATE INDEX events_venue_active_idx ON events (venue_id, end_date);

-- ---------------------------------------------------------------------
-- 4. Xác minh chủ quán
-- ---------------------------------------------------------------------
CREATE TABLE owner_claims (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venue_id     bigint NOT NULL REFERENCES venues (id) ON DELETE CASCADE,
    user_id      bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    evidence_key text   NOT NULL,                                     -- tệp giấy tờ trong MinIO
    status       text   NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reviewer_id  bigint REFERENCES users (id),
    reviewed_at  timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now()
);
-- một người chỉ có một yêu cầu đang chờ cho mỗi quán
CREATE UNIQUE INDEX owner_claims_one_pending ON owner_claims (venue_id, user_id) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------
-- 5. Đặt lịch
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
    user_id       bigint    REFERENCES users (id),                    -- null với khách đến trực tiếp, khoảng khóa
    kind          text      NOT NULL CHECK (kind IN ('ONLINE', 'WALK_IN', 'BLOCK')),
    period        tstzrange NOT NULL,                                 -- dạng [bắt đầu, kết thúc)
    status        text      NOT NULL DEFAULT 'PENDING'
                  CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED')),
    cancel_reason text      CHECK (cancel_reason IN
                  ('CUSTOMER_CANCELLED', 'OWNER_REJECTED', 'OWNER_CANCELLED', 'EXPIRED')),
    expires_at    timestamptz,                                        -- hạn giữ chỗ 15 phút
    price_total   integer   CHECK (price_total >= 0),
    price_detail  jsonb,                                              -- giá từng phần khi vắt qua hai mức giá
    price_list_id bigint    REFERENCES price_lists (id),
    contact_phone text,
    created_at    timestamptz NOT NULL DEFAULT now(),

    CHECK ((kind = 'ONLINE') = (user_id IS NOT NULL)),
    CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)),
    CHECK (status <> 'PENDING' OR expires_at IS NOT NULL),
    CHECK (NOT isempty(period) AND lower_inc(period) AND NOT upper_inc(period)),
    -- lưới 30 phút
    CHECK (extract(epoch FROM lower(period))::bigint % 1800 = 0
       AND extract(epoch FROM upper(period))::bigint % 1800 = 0),
    -- chống chồng lịch: chỉ đơn còn giữ chỗ mới bị so
    CONSTRAINT bookings_no_overlap
        EXCLUDE USING gist (room_id WITH =, period WITH &&)
        WHERE (status IN ('PENDING', 'CONFIRMED'))
);
CREATE INDEX bookings_user_idx    ON bookings (user_id, created_at DESC);
CREATE INDEX bookings_pending_idx ON bookings (expires_at) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------
-- 6. Pipeline AI (đặt trước thông báo vì notifications trỏ tới proposals)
-- ---------------------------------------------------------------------
CREATE TABLE jobs (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type         text     NOT NULL,                                   -- extract_price, read_post, geocode, crawl, send_notification...
    payload      jsonb    NOT NULL DEFAULT '{}',
    status       text     NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED')),
    attempts     smallint NOT NULL DEFAULT 0,
    run_at       timestamptz NOT NULL DEFAULT now(),
    locked_until timestamptz,                                         -- worker chết thì job được nhặt lại
    last_error   text,
    dedup_key    text UNIQUE,                                         -- vd crawl:12:2026-12-09:1
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX jobs_ready_idx ON jobs (run_at) WHERE status IN ('PENDING', 'RUNNING');

-- đánh thức worker ngay khi có job mới (worker LISTEN jobs, kèm vòng quét dự phòng 15 giây)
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
    target_id      bigint,                                            -- bản ghi bị thay đổi, null nếu tạo mới
    content        jsonb  NOT NULL,
    confidence     real   CHECK (confidence BETWEEN 0 AND 1),
    model          text   NOT NULL,
    prompt_version text   NOT NULL,
    input_hash     text   NOT NULL,
    base_version   int,                                               -- venues.data_version lúc so sánh
    status         text   NOT NULL DEFAULT 'PENDING'
                   CHECK (status IN ('PENDING', 'AWAITING_OWNER', 'APPROVED', 'REJECTED')),
    review_note    text,                                              -- lý do từ chối, vd quy tắc 30 ngày
    reviewer_id    bigint REFERENCES users (id),                      -- quản trị viên hoặc chủ quán
    reviewed_at    timestamptz,
    created_at     timestamptz NOT NULL DEFAULT now(),
    CHECK ((status IN ('APPROVED', 'REJECTED')) = (reviewer_id IS NOT NULL))
);
-- chạy lại tác vụ không sinh đề xuất trùng
CREATE UNIQUE INDEX proposals_dedup ON proposals (target_type, input_hash, prompt_version);
CREATE INDEX proposals_queue_idx ON proposals (status, confidence DESC) WHERE status IN ('PENDING', 'AWAITING_OWNER');

-- ---------------------------------------------------------------------
-- 7. Thông báo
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
-- 8. Vận hành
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
-- 9. Phân quyền: worker không ghi được dữ liệu chính thức, kết quả AI luôn phải qua duyệt
-- ---------------------------------------------------------------------
GRANT USAGE ON SCHEMA public TO musicbox_api, musicbox_worker;

-- API Server: đọc ghi toàn bộ dữ liệu nghiệp vụ, là nơi duy nhất duyệt đề xuất
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO musicbox_api;
-- bảng tạo ở các migration sau cũng tự có quyền cho API Server
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO musicbox_api;

-- Worker: chỉ đọc dữ liệu cần để so sánh, chỉ ghi nguồn, đề xuất, tác vụ, thông báo
GRANT SELECT ON users, venues, chains, room_types, price_lists, price_rules, events,
                opening_hours, sources, venue_pages, push_subscriptions, rooms, bookings,
                jobs, proposals, notifications TO musicbox_worker;
GRANT INSERT ON sources, proposals, notifications TO musicbox_worker;
GRANT INSERT, UPDATE ON jobs TO musicbox_worker;
-- ghi kết quả xử lý nguồn: CHANGED / NO_NEW_INFO / IRRELEVANT
GRANT UPDATE (result) ON sources TO musicbox_worker;
-- chuyển đề xuất AWAITING_OWNER quá 7 ngày sang PENDING; worker không ghi được reviewer_id
-- nên CHECK trên proposals chặn mọi cách tự APPROVED/REJECTED
GRANT UPDATE (status) ON proposals TO musicbox_worker;
GRANT UPDATE (channel_status) ON notifications TO musicbox_worker;
GRANT UPDATE (last_post_at) ON venue_pages TO musicbox_worker;
-- tác vụ định kỳ: hủy đơn chờ quá hạn, chuyển đơn đã qua giờ sang hoàn thành
GRANT UPDATE (status, cancel_reason) ON bookings TO musicbox_worker;
