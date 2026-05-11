ALTER TABLE groups ADD COLUMN ends_at TIMESTAMPTZ;
UPDATE groups SET ends_at = created_at + INTERVAL '30 days';
ALTER TABLE groups ALTER COLUMN ends_at SET NOT NULL;
CREATE INDEX idx_groups_ends_at ON groups(ends_at);
