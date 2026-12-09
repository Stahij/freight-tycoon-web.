import { createHash, randomBytes } from 'node:crypto';
import { TelegramAuthError, verifyTelegramInitData } from './telegram.js';

const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000;

function hashToken(token) {
  return createHash('sha256').update(token).digest('hex');
}

function publicUser(row) {
  return {
    id: row.id,
    telegramUserId: String(row.telegram_user_id),
    username: row.telegram_username,
    firstName: row.first_name,
    lastName: row.last_name
  };
}

export function createAuthService({ pool, botToken, now = () => Date.now() }) {
  if (!pool || typeof pool.query !== 'function' || typeof pool.connect !== 'function') {
    throw new TypeError('A PostgreSQL pool is required.');
  }

  return {
    async loginWithTelegram(initData) {
      if (!botToken) {
        const error = new Error('Telegram authentication is not configured.');
        error.code = 'AUTH_NOT_CONFIGURED';
        throw error;
      }

      const identity = verifyTelegramInitData(initData, botToken, { now: now() });
      const client = await pool.connect();
      const token = randomBytes(32).toString('base64url');
      const expiresAt = new Date(now() + SESSION_TTL_MS);

      try {
        await client.query('BEGIN');
        const result = await client.query(
          `INSERT INTO users
             (telegram_user_id, telegram_username, first_name, last_name)
           VALUES ($1, $2, $3, $4)
           ON CONFLICT (telegram_user_id) DO UPDATE SET
             telegram_username = EXCLUDED.telegram_username,
             first_name = EXCLUDED.first_name,
             last_name = EXCLUDED.last_name
           RETURNING id, telegram_user_id, telegram_username, first_name, last_name`,
          [identity.telegramUserId, identity.username, identity.firstName, identity.lastName]
        );
        const user = result.rows[0];
        await client.query(
          `INSERT INTO auth_sessions (user_id, token_hash, expires_at)
           VALUES ($1, $2, $3)`,
          [user.id, hashToken(token), expiresAt]
        );
        await client.query('COMMIT');
        return { token, user: publicUser(user), expiresAt };
      } catch (error) {
        await client.query('ROLLBACK');
        throw error;
      } finally {
        client.release();
      }
    },

    async getUserBySession(token) {
      if (typeof token !== 'string' || token.length < 32 || token.length > 128) return null;
      const result = await pool.query(
        `SELECT u.id, u.telegram_user_id, u.telegram_username, u.first_name, u.last_name
           FROM auth_sessions s
           JOIN users u ON u.id = s.user_id
          WHERE s.token_hash = $1 AND s.expires_at > now()`,
        [hashToken(token)]
      );
      return result.rows[0] ? publicUser(result.rows[0]) : null;
    },

    async revokeSession(token) {
      if (typeof token !== 'string' || token.length < 32 || token.length > 128) return;
      await pool.query('DELETE FROM auth_sessions WHERE token_hash = $1', [hashToken(token)]);
    }
  };
}

export { TelegramAuthError };
