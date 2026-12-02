ALTER TABLE live_sessions ADD COLUMN timetable_slot_id UUID REFERENCES timetable_slots(id) ON DELETE RESTRICT;
ALTER TABLE live_sessions ADD COLUMN lesson_date DATE;
ALTER TABLE live_sessions ADD CONSTRAINT ck_session_timetable_date CHECK ((timetable_slot_id IS NULL) = (lesson_date IS NULL));
CREATE UNIQUE INDEX uq_live_sessions_timetable_date ON live_sessions(timetable_slot_id,lesson_date) WHERE timetable_slot_id IS NOT NULL;
CREATE INDEX idx_live_sessions_schedule_status ON live_sessions(scheduled_start,scheduled_end,session_status);
