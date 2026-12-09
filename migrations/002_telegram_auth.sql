-- Telegram Mini App is the primary identity provider for the first game release.
-- Keep legacy email/password fields nullable for compatibility with existing development data.
ALTER TABLE users
  ALTER COLUMN email DROP NOT NULL,
  ALTER COLUMN password_hash DROP NOT NULL,
  ADD COLUMN telegram_user_id bigint,
  ADD COLUMN telegram_username text,
  ADD COLUMN first_name text,
  ADD COLUMN last_name text,
  ADD CONSTRAINT users_telegram_user_id_unique UNIQUE (telegram_user_id),
  ADD CONSTRAINT users_identity_required CHECK (telegram_user_id IS NOT NULL OR email IS NOT NULL);

CREATE TABLE auth_sessions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  token_hash char(64) NOT NULL UNIQUE,
  expires_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX auth_sessions_user_idx ON auth_sessions (user_id);
CREATE INDEX auth_sessions_expiry_idx ON auth_sessions (expires_at);
ALTER TABLE auth_sessions ENABLE ROW LEVEL SECURITY;
