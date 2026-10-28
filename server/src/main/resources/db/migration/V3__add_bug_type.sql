-- Bugs: something that's broken, tracked apart from new work
ALTER TABLE tickets DROP CONSTRAINT tickets_type_check;
ALTER TABLE tickets ADD CONSTRAINT tickets_type_check
    CHECK (type IN ('PROJECT', 'EPIC', 'STORY', 'SUBTASK', 'TASK', 'BUG'));
