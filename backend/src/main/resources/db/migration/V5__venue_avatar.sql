-- Venue avatar: the fanpage profile picture (collected by the worker, kept on venue_pages) or a picture
-- uploaded by an admin or the owner (kept on venues, written by the API only). The upload wins when shown.

-- uploaded picture, file store key avatars/<uuid>.<ext>
ALTER TABLE venues ADD COLUMN avatar_key text;

-- fanpage profile picture and the last attempt to read it (refreshed every 30 days)
ALTER TABLE venue_pages ADD COLUMN avatar_key text;
ALTER TABLE venue_pages ADD COLUMN avatar_checked_at timestamptz;

-- the worker stores the fanpage picture; it still cannot write venues
GRANT UPDATE (avatar_key, avatar_checked_at) ON venue_pages TO musicbox_worker;
