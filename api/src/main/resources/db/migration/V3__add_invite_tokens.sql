-- invite_tokens only (no role column on group_members)
CREATE TABLE invite_tokens (
  id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
  group_id   UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
  token      VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT uq_invite_tokens_group  UNIQUE (group_id),
  CONSTRAINT uq_invite_tokens_token  UNIQUE (token)
);
