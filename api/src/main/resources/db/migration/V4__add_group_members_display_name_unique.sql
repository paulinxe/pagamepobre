CREATE UNIQUE INDEX idx_group_members_group_display_name_unique
ON group_members (group_id, LOWER(display_name));