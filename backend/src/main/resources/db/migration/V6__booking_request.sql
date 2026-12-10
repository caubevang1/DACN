-- Several rooms booked at once: one booking per room, sharing the request id. The owner confirms or rejects the
-- whole request, notices go out once per request, and the pending limit counts requests instead of rooms.
-- Bookings made before (and walk-ins, blocks) have none and count as a request of their own.
ALTER TABLE bookings ADD COLUMN request_id uuid;
CREATE INDEX bookings_request_idx ON bookings (request_id) WHERE request_id IS NOT NULL;
