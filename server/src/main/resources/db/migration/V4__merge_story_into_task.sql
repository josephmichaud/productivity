-- Fewer types: stories become tasks and projects go away, leaving Epic, Task, Subtask and Bug.
-- A project becomes an epic, the closest type that's left. Each change goes in the ticket's
-- history, as a change through the API would.
INSERT INTO ticket_history (ticket_id, action, field_name, old_value, new_value)
SELECT ticket_id, 'UPDATED', 'type', type, CASE type WHEN 'STORY' THEN 'TASK' ELSE 'EPIC' END
FROM tickets
WHERE type IN ('STORY', 'PROJECT');

UPDATE tickets SET type = 'TASK', updated_at = now() WHERE type = 'STORY';
UPDATE tickets SET type = 'EPIC', updated_at = now() WHERE type = 'PROJECT';

ALTER TABLE tickets DROP CONSTRAINT tickets_type_check;
ALTER TABLE tickets ADD CONSTRAINT tickets_type_check
    CHECK (type IN ('EPIC', 'TASK', 'SUBTASK', 'BUG'));
