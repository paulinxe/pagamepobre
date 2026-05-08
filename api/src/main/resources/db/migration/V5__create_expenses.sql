CREATE TABLE expenses (
    id              UUID        PRIMARY KEY,
    group_id        UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    payer_id        UUID        NOT NULL REFERENCES users(id),
    amount_cents    INTEGER     NOT NULL CHECK (amount_cents > 0),
    description     VARCHAR(200) NOT NULL,
    created_by      UUID        NOT NULL REFERENCES users(id),
    idempotency_key TEXT        NOT NULL UNIQUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_expenses_group_id_created_at ON expenses(group_id, created_at DESC);
CREATE INDEX idx_expenses_idempotency_key   ON expenses(idempotency_key);

CREATE TABLE expense_participants (
    id          UUID    PRIMARY KEY,
    expense_id  UUID    NOT NULL REFERENCES expenses(id) ON DELETE CASCADE,
    user_id     UUID    NOT NULL REFERENCES users(id),
    UNIQUE (expense_id, user_id)
);

CREATE INDEX idx_expense_participants_expense_id ON expense_participants(expense_id);

CREATE TABLE balance_snapshots (
    id                  UUID        PRIMARY KEY,
    group_id            UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    user_id             UUID        NOT NULL REFERENCES users(id),
    net_balance_cents   INTEGER     NOT NULL,
    computed_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (group_id, user_id)
);
