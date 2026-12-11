import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { timingSafeEqual } from 'node:crypto';
import { TelegramAuthError } from './telegram.js';

const SESSION_COOKIE = 'ft_session';
const SESSION_MAX_AGE_SECONDS = 30 * 24 * 60 * 60;
const MAX_BODY_BYTES = 16 * 1024;
const STATIC_ASSETS = new Map([
  ['/', { file: new URL('../miniapp.html', import.meta.url), type: 'text/html; charset=utf-8' }],
  ['/miniapp.html', { file: new URL('../miniapp.html', import.meta.url), type: 'text/html; charset=utf-8' }],
  ['/miniapp.css', { file: new URL('../miniapp.css', import.meta.url), type: 'text/css; charset=utf-8' }],
  ['/src/miniapp.js', { file: new URL('../src/miniapp.js', import.meta.url), type: 'text/javascript; charset=utf-8' }]
]);

function sendJson(response, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  response.writeHead(statusCode, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': Buffer.byteLength(body),
    'cache-control': 'no-store',
    'x-content-type-options': 'nosniff',
    ...extraHeaders
  });
  response.end(body);
}

async function readJsonBody(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) {
      const error = new Error('Request body is too large.');
      error.statusCode = 413;
      throw error;
    }
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    const error = new Error('Request body must be valid JSON.');
    error.statusCode = 400;
    throw error;
  }
}

function getCookie(request, name) {
  const header = request.headers.cookie ?? '';
  for (const part of header.split(';')) {
    const separator = part.indexOf('=');
    if (separator < 0) continue;
    if (part.slice(0, separator).trim() === name) return part.slice(separator + 1).trim();
  }
  return null;
}

function setSessionCookie(token, secure) {
  return `${SESSION_COOKIE}=${token}; Path=/; HttpOnly; SameSite=Lax; Max-Age=${SESSION_MAX_AGE_SECONDS}${secure ? '; Secure' : ''}`;
}

function clearSessionCookie(secure) {
  return `${SESSION_COOKIE}=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0${secure ? '; Secure' : ''}`;
}

export function createHttpServer({
  checkDatabase = async () => true,
  auth = null,
  companyService = null,
  fleetService = null,
  bot = null,
  webhookSecret = process.env.TELEGRAM_WEBHOOK_SECRET,
  secureCookies = process.env.NODE_ENV === 'production'
} = {}) {
  return createServer(async (request, response) => {
    const url = new URL(request.url ?? '/', 'http://localhost');

    if (request.method === 'GET' && url.pathname === '/health/live') {
      sendJson(response, 200, { status: 'ok', service: 'freight-tycoon-api' });
      return;
    }

    if (request.method === 'GET' && url.pathname === '/health/ready') {
      try {
        const databaseReady = await checkDatabase();
        if (!databaseReady) {
          sendJson(response, 503, { status: 'not_ready', database: 'unavailable' });
          return;
        }
        sendJson(response, 200, { status: 'ready', database: 'connected' });
      } catch {
        sendJson(response, 503, { status: 'not_ready', database: 'unavailable' });
      }
      return;
    }

    if (request.method === 'POST' && url.pathname === '/api/telegram/webhook') {
      if (!bot || !webhookSecret) {
        sendJson(response, 503, { error: 'telegram_bot_unavailable' });
        return;
      }
      const suppliedSecret = request.headers['x-telegram-bot-api-secret-token'];
      const supplied = Buffer.from(typeof suppliedSecret === 'string' ? suppliedSecret : '');
      const expected = Buffer.from(webhookSecret);
      if (supplied.length !== expected.length || !timingSafeEqual(supplied, expected)) {
        sendJson(response, 401, { error: 'unauthorized' });
        return;
      }
      try {
        const update = await readJsonBody(request);
        await bot.handleUpdate(update);
        sendJson(response, 200, { ok: true });
      } catch (error) {
        sendJson(response, error.statusCode ?? 500, {
          error: error.statusCode === 400 ? 'invalid_json' : 'webhook_failed'
        });
      }
      return;
    }

    if (request.method === 'POST' && url.pathname === '/api/auth/telegram') {
      if (!auth) {
        sendJson(response, 503, { error: 'auth_unavailable' });
        return;
      }
      try {
        const body = await readJsonBody(request);
        if (!body || typeof body.initData !== 'string') {
          sendJson(response, 400, { error: 'init_data_required' });
          return;
        }
        const result = await auth.loginWithTelegram(body.initData);
        sendJson(response, 200, { user: result.user }, {
          'set-cookie': setSessionCookie(result.token, secureCookies)
        });
      } catch (error) {
        if (error instanceof TelegramAuthError) {
          sendJson(response, 401, { error: 'telegram_auth_invalid' });
        } else if (error.code === 'AUTH_NOT_CONFIGURED') {
          sendJson(response, 503, { error: 'auth_unavailable' });
        } else {
          sendJson(response, error.statusCode ?? 500, {
            error: error.statusCode === 400 ? 'invalid_json' : 'internal_error'
          });
        }
      }
      return;
    }

    if (request.method === 'GET' && url.pathname === '/api/me') {
      if (!auth) {
        sendJson(response, 503, { error: 'auth_unavailable' });
        return;
      }
      try {
        const user = await auth.getUserBySession(getCookie(request, SESSION_COOKIE));
        if (!user) {
          sendJson(response, 401, { error: 'unauthorized' });
          return;
        }
        sendJson(response, 200, { user });
      } catch {
        sendJson(response, 500, { error: 'internal_error' });
      }
      return;
    }

    if (request.method === 'GET' && url.pathname === '/api/company') {
      if (!auth || !companyService) {
        sendJson(response, 503, { error: 'company_unavailable' });
        return;
      }
      try {
        const user = await auth.getUserBySession(getCookie(request, SESSION_COOKIE));
        if (!user) {
          sendJson(response, 401, { error: 'unauthorized' });
          return;
        }
        const company = await companyService.getForUser(user.id);
        if (!company) {
          sendJson(response, 404, { error: 'company_not_found' });
          return;
        }
        sendJson(response, 200, { company });
      } catch {
        sendJson(response, 500, { error: 'internal_error' });
      }
      return;
    }

    if (request.method === 'POST' && url.pathname === '/api/companies') {
      if (!auth || !companyService) {
        sendJson(response, 503, { error: 'company_unavailable' });
        return;
      }
      try {
        const user = await auth.getUserBySession(getCookie(request, SESSION_COOKIE));
        if (!user) {
          sendJson(response, 401, { error: 'unauthorized' });
          return;
        }
        const body = await readJsonBody(request);
        if (!body || typeof body.name !== 'string') {
          sendJson(response, 400, { error: 'company_name_required' });
          return;
        }
        const company = await companyService.createForUser(user.id, body.name);
        sendJson(response, 201, { company });
      } catch (error) {
        if (error.code === 'COMPANY_NAME_INVALID') {
          sendJson(response, 400, { error: 'company_name_invalid' });
        } else if (error.code === 'COMPANY_ALREADY_EXISTS') {
          sendJson(response, 409, { error: 'company_already_exists' });
        } else {
          sendJson(response, error.statusCode ?? 500, {
            error: error.statusCode === 400 ? 'invalid_json' : 'internal_error'
          });
        }
      }
      return;
    }

    if ((request.method === 'GET' && url.pathname === '/api/game/state') || (request.method === 'POST' && (url.pathname === '/api/game/dispatch' || url.pathname === '/api/game/tick'))) {
      if (!auth || !companyService || !fleetService) {
        sendJson(response, 503, { error: 'game_unavailable' });
        return;
      }
      try {
        const user = await auth.getUserBySession(getCookie(request, SESSION_COOKIE));
        if (!user) { sendJson(response, 401, { error: 'unauthorized' }); return; }
        const company = await companyService.getForUser(user.id);
        if (!company) { sendJson(response, 404, { error: 'company_not_found' }); return; }
        if (request.method === 'GET') {
          sendJson(response, 200, { game: await fleetService.getState(company.id) });
          return;
        }
        if (url.pathname === '/api/game/tick') {
          await fleetService.advanceWorld(company.id);
          sendJson(response, 200, { game: await fleetService.getState(company.id) });
          return;
        }
        const body = await readJsonBody(request);
        if (!body || typeof body.contractId !== 'string' || typeof body.vehicleId !== 'string' || typeof body.driverId !== 'string') {
          sendJson(response, 400, { error: 'dispatch_fields_required' }); return;
        }
        const trip = await fleetService.dispatch(company.id, body.contractId, body.vehicleId, body.driverId);
        sendJson(response, 201, { trip, game: await fleetService.getState(company.id) });
      } catch (error) {
        const status = error.code === 'RESOURCE_UNAVAILABLE' ? 409
          : error.code === 'RESOURCE_NOT_READY' || error.code === 'INSUFFICIENT_FUNDS' ? 400
          : error.statusCode ?? 500;
        sendJson(response, status, { error: error.code?.toLowerCase() ?? 'game_request_failed' });
      }
      return;
    }

    if (request.method === 'POST' && url.pathname === '/api/auth/logout') {
      if (auth) {
        try {
          await auth.revokeSession(getCookie(request, SESSION_COOKIE));
        } catch {
          sendJson(response, 500, { error: 'internal_error' });
          return;
        }
      }
      sendJson(response, 200, { status: 'ok' }, {
        'set-cookie': clearSessionCookie(secureCookies)
      });
      return;
    }

    if (request.method === 'GET' && STATIC_ASSETS.has(url.pathname)) {
      const asset = STATIC_ASSETS.get(url.pathname);
      try {
        const body = await readFile(asset.file);
        response.writeHead(200, {
          'content-type': asset.type,
          'content-length': body.length,
          'cache-control': 'no-cache',
          'x-content-type-options': 'nosniff',
          'referrer-policy': 'no-referrer',
          'content-security-policy': "default-src 'self'; script-src 'self' https://telegram.org; style-src 'self' 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'self'"
        });
        response.end(body);
      } catch {
        sendJson(response, 500, { error: 'asset_unavailable' });
      }
      return;
    }

    sendJson(response, 404, { error: 'not_found' });
  });
}
