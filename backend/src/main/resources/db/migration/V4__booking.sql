-- Phase 6: booking and notification channels. Tables already exist in V1 (bookings, push_subscriptions,
-- users.telegram_*); only worker grants are added here.

-- worker: link a Telegram chat from the bot's /start <code> (long polling runs in the worker)
GRANT UPDATE (telegram_chat_id, telegram_link_code, telegram_link_expires_at) ON users TO musicbox_worker;

-- worker: drop push subscriptions the push service reports gone (404/410)
GRANT DELETE ON push_subscriptions TO musicbox_worker;

-- schedule lookups by room and time
CREATE INDEX bookings_room_period_idx ON bookings USING gist (room_id, period);
