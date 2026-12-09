import test from 'node:test';
import assert from 'node:assert/strict';
import { createHttpServer } from '../server/app.js';

async function withServer(options, run) {
  const server = createHttpServer(options);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const address = server.address();
  try {
    await run(`http://127.0.0.1:${address.port}`);
  } finally {
    await new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
  }
}

test('liveness endpoint responds without requiring a database', async () => {
  await withServer({}, async (baseUrl) => {
    const response = await fetch(`${baseUrl}/health/live`);
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { status: 'ok', service: 'freight-tycoon-api' });
    assert.equal(response.headers.get('cache-control'), 'no-store');
  });
});

test('readiness endpoint confirms database availability', async () => {
  let checked = false;
  await withServer({ checkDatabase: async () => { checked = true; return true; } }, async (baseUrl) => {
    const response = await fetch(`${baseUrl}/health/ready`);
    assert.equal(response.status, 200);
    assert.equal(checked, true);
    assert.deepEqual(await response.json(), { status: 'ready', database: 'connected' });
  });
});

test('readiness endpoint returns 503 when database check fails', async () => {
  await withServer({ checkDatabase: async () => { throw new Error('database offline'); } }, async (baseUrl) => {
    const response = await fetch(`${baseUrl}/health/ready`);
    assert.equal(response.status, 503);
    assert.deepEqual(await response.json(), { status: 'not_ready', database: 'unavailable' });
  });
});

test('unknown API paths return JSON 404', async () => {
  await withServer({}, async (baseUrl) => {
    const response = await fetch(`${baseUrl}/api/unknown`);
    assert.equal(response.status, 404);
    assert.deepEqual(await response.json(), { error: 'not_found' });
  });
});


import { createHmac } from 'node:crypto';
import { verifyTelegramInitData, TelegramAuthError } from '../server/telegram.js';

const telegramTestToken = '123456789:TEST_TOKEN_FOR_UNIT_TESTS_ONLY';
const telegramTestNow = 1_800_000_000_000;

function makeTelegramInitData(authDate = Math.floor(telegramTestNow / 1000)) {
  const fields = {
    auth_date: String(authDate),
    user: JSON.stringify({ id: 123456789, first_name: 'Test', username: 'test_player' })
  };
  const checkString = Object.entries(fields)
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
    .map(([key, value]) => key + '=' + value)
    .join('\n');
  const secret = createHmac('sha256', 'WebAppData').update(telegramTestToken).digest();
  const hash = createHmac('sha256', secret).update(checkString).digest('hex');
  const params = new URLSearchParams(fields);
  params.set('hash', hash);
  return params.toString();
}

test('Telegram initData signature is verified and user ID is normalized', () => {
  const identity = verifyTelegramInitData(makeTelegramInitData(), telegramTestToken, {
    now: telegramTestNow
  });
  assert.equal(identity.telegramUserId, '123456789');
  assert.equal(identity.firstName, 'Test');
  assert.equal(identity.username, 'test_player');
});

test('Telegram initData rejects a modified field', () => {
  const tampered = makeTelegramInitData().replace('test_player', 'attacker');
  assert.throws(
    () => verifyTelegramInitData(tampered, telegramTestToken, { now: telegramTestNow }),
    TelegramAuthError
  );
});

test('Telegram initData rejects expired data', () => {
  const stale = makeTelegramInitData(Math.floor(telegramTestNow / 1000) - 3601);
  assert.throws(
    () => verifyTelegramInitData(stale, telegramTestToken, { now: telegramTestNow }),
    TelegramAuthError
  );
});

test('Telegram initData rejects duplicate fields', () => {
  const duplicate = makeTelegramInitData() + '&auth_date=1800000000';
  assert.throws(
    () => verifyTelegramInitData(duplicate, telegramTestToken, { now: telegramTestNow }),
    TelegramAuthError
  );
});

test('Telegram login sets an HttpOnly session cookie and /api/me reads it', async () => {
  const fakeAuth = {
    async loginWithTelegram(initData) {
      assert.equal(initData, 'verified-test-init-data');
      return {
        token: 'a'.repeat(43),
        user: { id: 'player-1', telegramUserId: '123456789', firstName: 'Test' }
      };
    },
    async getUserBySession(token) {
      return token === 'a'.repeat(43)
        ? { id: 'player-1', telegramUserId: '123456789', firstName: 'Test' }
        : null;
    },
    async revokeSession() {}
  };

  await withServer({ auth: fakeAuth }, async (baseUrl) => {
    const login = await fetch(baseUrl + '/api/auth/telegram', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ initData: 'verified-test-init-data' })
    });
    assert.equal(login.status, 200);
    assert.match(login.headers.get('set-cookie'), /HttpOnly/);
    assert.match(login.headers.get('set-cookie'), /SameSite=Lax/);

    const me = await fetch(baseUrl + '/api/me', {
      headers: { cookie: 'ft_session=' + 'a'.repeat(43) }
    });
    assert.equal(me.status, 200);
    assert.equal((await me.json()).user.telegramUserId, '123456789');
  });
});

test('logout clears the session cookie', async () => {
  await withServer({ auth: { revokeSession: async () => {} } }, async (baseUrl) => {
    const response = await fetch(baseUrl + '/api/auth/logout', { method: 'POST' });
    assert.equal(response.status, 200);
    assert.match(response.headers.get('set-cookie'), /Max-Age=0/);
  });
});
