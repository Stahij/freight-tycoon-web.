import { createServer } from 'node:http';

function sendJson(response, statusCode, payload) {
  const body = JSON.stringify(payload);
  response.writeHead(statusCode, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': Buffer.byteLength(body),
    'cache-control': 'no-store',
    'x-content-type-options': 'nosniff'
  });
  response.end(body);
}

export function createHttpServer({ checkDatabase = async () => true } = {}) {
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

    sendJson(response, 404, { error: 'not_found' });
  });
}
