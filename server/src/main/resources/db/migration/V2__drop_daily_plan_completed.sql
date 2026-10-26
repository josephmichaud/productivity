-- Completion of a day's picks isn't tracked for now; a ticket's own status and completed_at cover it.
ALTER TABLE daily_plan DROP COLUMN completed;
