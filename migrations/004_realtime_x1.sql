-- Enforce the product's real-time x1 baseline for the legacy world clock field.
-- Current trip progression uses started_at/eta_at directly and does not read this field.
ALTER TABLE world_state
  ALTER COLUMN game_minutes_per_real_minute SET DEFAULT 1;

UPDATE world_state
SET game_minutes_per_real_minute = 1,
    updated_at = now()
WHERE game_minutes_per_real_minute <> 1;
