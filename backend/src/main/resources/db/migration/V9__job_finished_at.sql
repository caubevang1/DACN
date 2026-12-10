-- when a job finished, for "done in the last 24 hours" on the admin job page
ALTER TABLE jobs ADD COLUMN finished_at timestamptz;
CREATE INDEX jobs_finished_idx ON jobs (finished_at) WHERE status = 'DONE';
