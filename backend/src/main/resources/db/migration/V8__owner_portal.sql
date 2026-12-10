-- Owner portal: online booking switch, check-in, claim roles with several evidence files, posts with several images.

-- the owner may stop taking online bookings without hiding the venue
ALTER TABLE venues ADD COLUMN accepts_online_booking boolean NOT NULL DEFAULT true;

-- set when the owner marks that the customer has arrived
ALTER TABLE bookings ADD COLUMN checked_in_at timestamptz;

-- why the claimant manages the venue
ALTER TABLE owner_claims ADD COLUMN role text CHECK (role IN ('OWNER', 'MANAGER', 'FANPAGE', 'OTHER'));

-- evidence: up to 5 files per request (images or PDF in S3)
ALTER TABLE owner_claims ADD COLUMN evidence_keys text[] NOT NULL DEFAULT '{}';
UPDATE owner_claims SET evidence_keys = ARRAY[evidence_key];
ALTER TABLE owner_claims DROP COLUMN evidence_key;
ALTER TABLE owner_claims ADD CONSTRAINT owner_claims_evidence_count
    CHECK (cardinality(evidence_keys) BETWEEN 1 AND 5);

ALTER TABLE removal_requests ADD COLUMN evidence_keys text[] NOT NULL DEFAULT '{}';
UPDATE removal_requests SET evidence_keys = ARRAY[evidence_key] WHERE evidence_key IS NOT NULL;
ALTER TABLE removal_requests DROP COLUMN evidence_key;
ALTER TABLE removal_requests ADD CONSTRAINT removal_requests_evidence_count
    CHECK (cardinality(evidence_keys) <= 5);

-- an owner post may carry up to 5 images: file_key is the first, the rest follow in order
ALTER TABLE sources ADD COLUMN more_file_keys text[] NOT NULL DEFAULT '{}'
    CHECK (cardinality(more_file_keys) <= 4);
