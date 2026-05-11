ALTER TABLE group_members ALTER COLUMN user_id DROP NOT NULL;

ALTER TABLE group_members DROP CONSTRAINT group_members_group_id_user_id_key;
CREATE UNIQUE INDEX idx_group_members_group_user_unique
  ON group_members(group_id, user_id) WHERE user_id IS NOT NULL;
