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


test('authenticated player can create a company and retrieve it', async () => {
  let createdName = null;
  const fakeAuth = {
    async getUserBySession(token) {
      return token === 'b'.repeat(43) ? { id: 'player-2' } : null;
    }
  };
  const fakeCompanyService = {
    async createForUser(userId, name) {
      assert.equal(userId, 'player-2');
      createdName = name;
      return { id: 'company-1', name, reputation: 50 };
    },
    async getForUser(userId) {
      assert.equal(userId, 'player-2');
      return createdName ? { id: 'company-1', name: createdName, reputation: 50 } : null;
    }
  };

  await withServer({ auth: fakeAuth, companyService: fakeCompanyService }, async (baseUrl) => {
    const headers = {
      cookie: 'ft_session=' + 'b'.repeat(43),
      'content-type': 'application/json'
    };
    const created = await fetch(baseUrl + '/api/companies', {
      method: 'POST',
      headers,
      body: JSON.stringify({ name: 'Northern Freight' })
    });
    assert.equal(created.status, 201);
    assert.equal((await created.json()).company.name, 'Northern Freight');

    const loaded = await fetch(baseUrl + '/api/company', {
      headers: { cookie: headers.cookie }
    });
    assert.equal(loaded.status, 200);
    assert.equal((await loaded.json()).company.id, 'company-1');
  });
});

test('company creation rejects unauthenticated requests', async () => {
  await withServer({
    auth: { getUserBySession: async () => null },
    companyService: { createForUser: async () => { throw new Error('must not be called'); } }
  }, async (baseUrl) => {
    const response = await fetch(baseUrl + '/api/companies', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ name: 'Test Company' })
    });
    assert.equal(response.status, 401);
    assert.deepEqual(await response.json(), { error: 'unauthorized' });
  });
});


test('root serves the Telegram Mini App from the same origin as the API', async () => {
  await withServer({}, async (baseUrl) => {
    const response = await fetch(baseUrl + '/');
    const html = await response.text();
    assert.equal(response.status, 200);
    assert.match(response.headers.get('content-type'), /text\/html/);
    assert.match(html, /telegram-web-app\.js/);
    assert.match(html, /src\/miniapp\.js/);
    assert.match(response.headers.get('content-security-policy'), /https:\/\/telegram\.org/);
  });
});

test('Mini App assets are served from an explicit allowlist', async () => {
  await withServer({}, async (baseUrl) => {
    const css = await fetch(baseUrl + '/miniapp.css');
    assert.equal(css.status, 200);
    assert.match(css.headers.get('content-type'), /text\/css/);

    const js = await fetch(baseUrl + '/src/miniapp.js');
    const source = await js.text();
    assert.equal(js.status, 200);
    assert.match(source, /window[.]Telegram/);
    assert.match(source, /\/api\/auth\/telegram/);

    const unknown = await fetch(baseUrl + '/src/secret.js');
    assert.equal(unknown.status, 404);
    assert.deepEqual(await unknown.json(), { error: 'not_found' });
  });
});


import { createTelegramBotService } from '../server/bot.js';

test('Telegram bot sends a Mini App launch button for /start', async () => {
  let requestUrl = '';
  let requestBody;
  const bot = createTelegramBotService({
    token: '123456789:UNIT_TEST_TOKEN',
    miniAppUrl: 'https://freight.example.com/',
    fetchImpl: async (url, options) => {
      requestUrl = url;
      requestBody = JSON.parse(options.body);
      return new Response(JSON.stringify({ ok: true, result: true }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      });
    }
  });

  const result = await bot.handleUpdate({
    message: { text: '/start', chat: { id: 12345 }, from: { is_bot: false } }
  });
  assert.deepEqual(result, { handled: true });
  assert.match(requestUrl, /sendMessage$/);
  assert.equal(requestBody.chat_id, '12345');
  assert.equal(requestBody.reply_markup.inline_keyboard[0][0].text, '🚚 Играть');
  assert.equal(requestBody.reply_markup.inline_keyboard[0][0].web_app.url, 'https://freight.example.com/');
});

test('Telegram bot refuses non-HTTPS Mini App URLs', () => {
  assert.throws(
    () => createTelegramBotService({
      token: '123456789:UNIT_TEST_TOKEN',
      miniAppUrl: 'http://freight.example.com'
    }),
    /HTTPS/
  );
});

test('Telegram webhook requires the configured secret header', async () => {
  let handled = 0;
  const bot = { async handleUpdate() { handled += 1; } };
  await withServer({ bot, webhookSecret: 'webhook_secret_123' }, async (baseUrl) => {
    const denied = await fetch(baseUrl + '/api/telegram/webhook', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ update_id: 1 })
    });
    assert.equal(denied.status, 401);
    assert.equal(handled, 0);

    const accepted = await fetch(baseUrl + '/api/telegram/webhook', {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        'x-telegram-bot-api-secret-token': 'webhook_secret_123'
      },
      body: JSON.stringify({ update_id: 2 })
    });
    assert.equal(accepted.status, 200);
    assert.deepEqual(await accepted.json(), { ok: true });
    assert.equal(handled, 1);
  });
});


test('Telegram bot configures menu button and webhook with HTTPS URLs', async () => {
  const calls = [];
  const bot = createTelegramBotService({
    token: '123456789:UNIT_TEST_TOKEN',
    miniAppUrl: 'https://freight.example.com/',
    fetchImpl: async (url, options) => {
      calls.push({ url, body: JSON.parse(options.body) });
      return new Response(JSON.stringify({ ok: true, result: true }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      });
    }
  });

  await bot.configureMenuButton();
  await bot.setWebhook('https://freight.example.com/api/telegram/webhook', 'secret_123');
  assert.match(calls[0].url, /setChatMenuButton$/);
  assert.equal(calls[0].body.menu_button.web_app.url, 'https://freight.example.com/');
  assert.match(calls[1].url, /setWebhook$/);
  assert.equal(calls[1].body.url, 'https://freight.example.com/api/telegram/webhook');
  assert.equal(calls[1].body.secret_token, 'secret_123');
  assert.deepEqual(calls[1].body.allowed_updates, ['message']);
});
