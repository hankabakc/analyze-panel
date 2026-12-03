-- Ödev yapılma aralığı: tek teslim günü yerine [starts_at, ends_at] (UTC).
-- starts_at NULL = "şu tarihe kadar". Eski teslim günü, İstanbul saatiyle gün sonuna taşınır.
ALTER TABLE study_plans ADD COLUMN starts_at TIMESTAMP WITH TIME ZONE NULL;
ALTER TABLE study_plans ADD COLUMN ends_at TIMESTAMP WITH TIME ZONE;
UPDATE study_plans SET ends_at = (due_date + TIME '23:59:59') AT TIME ZONE 'Europe/Istanbul';
ALTER TABLE study_plans ALTER COLUMN ends_at SET NOT NULL;
ALTER TABLE study_plans DROP COLUMN due_date;
ALTER TABLE study_plans ADD CONSTRAINT chk_study_plans_window CHECK (starts_at IS NULL OR starts_at < ends_at);
