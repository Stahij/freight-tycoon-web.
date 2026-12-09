import { createHmac, timingSafeEqual } from 'node:crypto';

export class TelegramAuthError extends Error {
  constructor(message = 'Telegram init data is invalid.') {
    super(message);
    this.name = 'TelegramAuthError';
  }
}

export function verifyTelegramInitData(initData, botToken, {
  now = Date.now(),
  maxAgeSeconds = 3600,
  futureToleranceSeconds = 30
} = {}) {
  if (typeof botToken !== 'string' || botToken.length < 10) {
    throw new Error('TELEGRAM_BOT_TOKEN is not configured.');
  }
  if (typeof initData !== 'string' || !initData || initData.length > 16384) {
    throw new TelegramAuthError();
  }

  const params = new URLSearchParams(initData);
  const entries = [...params.entries()];
  const fields = new Map();
  for (const [key, value] of entries) {
    if (fields.has(key)) throw new TelegramAuthError('Duplicate init data field.');
    fields.set(key, value);
  }

  const hash = fields.get('hash');
  if (!hash || !/^[a-f0-9]{64}$/i.test(hash)) {
    throw new TelegramAuthError('Missing or malformed Telegram hash.');
  }

  const checkString = entries
    .filter(([key]) => key !== 'hash')
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
    .map(([key, value]) => key + '=' + value)
    .join('\n');

  const secretKey = createHmac('sha256', 'WebAppData').update(botToken).digest();
  const expected = createHmac('sha256', secretKey).update(checkString).digest();
  const supplied = Buffer.from(hash, 'hex');
  if (supplied.length !== expected.length || !timingSafeEqual(supplied, expected)) {
    throw new TelegramAuthError('Telegram signature mismatch.');
  }

  const authDate = Number(fields.get('auth_date'));
  const nowSeconds = Math.floor(now / 1000);
  if (!Number.isSafeInteger(authDate)
      || authDate <= 0
      || authDate > nowSeconds + futureToleranceSeconds
      || nowSeconds - authDate > maxAgeSeconds) {
    throw new TelegramAuthError('Telegram init data has expired.');
  }

  let user;
  try {
    user = JSON.parse(fields.get('user') || 'null');
  } catch {
    throw new TelegramAuthError('Malformed Telegram user.');
  }
  if (!user || typeof user !== 'object' || Array.isArray(user)) {
    throw new TelegramAuthError('Telegram user is missing.');
  }

  const id = typeof user.id === 'number' && Number.isSafeInteger(user.id)
    ? String(user.id)
    : user.id;
  if (typeof id !== 'string' || !/^\d{1,20}$/.test(id) || BigInt(id) <= 0n) {
    throw new TelegramAuthError('Invalid Telegram user ID.');
  }

  const clean = (value, limit) => typeof value === 'string' ? value.slice(0, limit) : null;
  return {
    telegramUserId: id,
    username: clean(user.username, 64),
    firstName: clean(user.first_name, 128),
    lastName: clean(user.last_name, 128)
  };
}
