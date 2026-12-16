-- name of a walk-in customer, typed by the owner; online bookings take the account's display name
ALTER TABLE bookings ADD COLUMN contact_name text CHECK (char_length(contact_name) <= 100);
