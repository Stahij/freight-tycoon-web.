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
