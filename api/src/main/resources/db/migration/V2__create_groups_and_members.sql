CREATE TABLE groups (
  id          UUID        PRIMARY KEY,
  name        VARCHAR(50) NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE group_members (
  id           UUID        PRIMARY KEY,
  group_id     UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
  user_id      UUID        NOT NULL REFERENCES users(id),
  status       VARCHAR(10) NOT NULL DEFAULT 'approved' CHECK (status IN ('approved', 'pending')),
  display_name VARCHAR(50) NOT NULL,
  joined_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (group_id, user_id)
);

CREATE INDEX idx_group_members_user_id   ON group_members(user_id);
CREATE INDEX idx_group_members_group_id  ON group_members(group_id);
