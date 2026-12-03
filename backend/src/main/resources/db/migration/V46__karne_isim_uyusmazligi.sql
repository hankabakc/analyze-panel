-- Karnedeki öğrenci adı seçilen öğrenciyle uyuşmazsa öğretmene uyarı gösterilir.
-- Adın kendisi saklanmaz; yalnızca karşılaştırmanın sonucu tutulur.
ALTER TABLE analysis_reports ADD COLUMN name_mismatch BOOLEAN NOT NULL DEFAULT FALSE;
