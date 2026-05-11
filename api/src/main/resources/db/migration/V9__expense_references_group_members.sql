-- Step 1: Drop old FK constraints first (so we can update data without violating them)
ALTER TABLE expenses DROP CONSTRAINT expenses_payer_id_fkey;
ALTER TABLE expense_participants DROP CONSTRAINT expense_participants_expense_id_user_id_key;
ALTER TABLE expense_participants DROP CONSTRAINT expense_participants_user_id_fkey;
ALTER TABLE balance_snapshots DROP CONSTRAINT balance_snapshots_group_id_user_id_key;
ALTER TABLE balance_snapshots DROP CONSTRAINT balance_snapshots_user_id_fkey;

-- Step 2: Convert payer_id from users.id to group_members.id
UPDATE expenses e SET payer_id = gm.id
FROM group_members gm
WHERE gm.group_id = e.group_id AND gm.user_id = e.payer_id;

-- Step 3: Convert expense_participants.user_id to group_members.id
UPDATE expense_participants ep SET user_id = gm.id
FROM expenses e, group_members gm
WHERE e.id = ep.expense_id
  AND gm.group_id = e.group_id
  AND gm.user_id = ep.user_id;

-- Step 4: Convert balance_snapshots.user_id to group_members.id
UPDATE balance_snapshots bs SET user_id = gm.id
FROM group_members gm
WHERE gm.group_id = bs.group_id AND gm.user_id = bs.user_id;

-- Step 5: Re-point expenses FK to group_members
ALTER TABLE expenses ADD CONSTRAINT fk_expenses_payer_member
  FOREIGN KEY (payer_id) REFERENCES group_members(id);

-- Step 6: Re-point expense_participants FK and rename column
ALTER TABLE expense_participants RENAME COLUMN user_id TO member_id;
ALTER TABLE expense_participants ADD CONSTRAINT expense_participants_expense_id_member_id_key
  UNIQUE (expense_id, member_id);
ALTER TABLE expense_participants ADD CONSTRAINT fk_expense_participants_member
  FOREIGN KEY (member_id) REFERENCES group_members(id);

-- Step 7: Re-point balance_snapshots FK and rename column
ALTER TABLE balance_snapshots RENAME COLUMN user_id TO member_id;
ALTER TABLE balance_snapshots ADD CONSTRAINT balance_snapshots_group_id_member_id_key
  UNIQUE (group_id, member_id);
ALTER TABLE balance_snapshots ADD CONSTRAINT fk_balance_snapshots_member
  FOREIGN KEY (member_id) REFERENCES group_members(id);
