ALTER TABLE expenses DROP CONSTRAINT fk_expenses_payer_member;
ALTER TABLE expenses ADD CONSTRAINT fk_expenses_payer_member
  FOREIGN KEY (payer_id) REFERENCES group_members(id) ON DELETE CASCADE;

ALTER TABLE expense_participants DROP CONSTRAINT fk_expense_participants_member;
ALTER TABLE expense_participants ADD CONSTRAINT fk_expense_participants_member
  FOREIGN KEY (member_id) REFERENCES group_members(id) ON DELETE CASCADE;

ALTER TABLE balance_snapshots DROP CONSTRAINT fk_balance_snapshots_member;
ALTER TABLE balance_snapshots ADD CONSTRAINT fk_balance_snapshots_member
  FOREIGN KEY (member_id) REFERENCES group_members(id) ON DELETE CASCADE;
