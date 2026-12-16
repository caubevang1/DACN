-- A new token on every claim also distinguishes retries after an admin reset of attempts.
ALTER TABLE jobs ADD COLUMN claim_token uuid;
