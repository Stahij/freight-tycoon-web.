import test from 'node:test';
import assert from 'node:assert/strict';
import { createFleetService } from '../server/fleet.js';

function makePool(handler) {
  const calls = [];
  const query = async (sql, params = []) => {
    const normalized = sql.trim();
    calls.push({ sql: normalized, params });
    return handler(normalized, params, calls);
  };
  return {
    calls,
    async connect() { return { query, release() {} }; },
    query
  };
}

const contract = { id: 'contract-1', distance_km: 650, estimated_minutes: 600, cargo_weight_kg: 18000 };
const vehicle = { id: 'truck-1', status: 'available', capacity_kg: 24000, condition: 85 };
const driver = { id: 'driver-1', status: 'available' };

test('dispatch reserves resources, sets ETA and charges fuel', async () => {
  const pool = makePool(sql => {
    if (sql.startsWith('SELECT id FROM companies')) return { rows: [{ id: 'company-1' }], rowCount: 1 };
    if (sql.includes('SELECT c.*,r.distance_km')) return { rows: [contract], rowCount: 1 };
    if (sql.startsWith('SELECT * FROM vehicles')) return { rows: [vehicle], rowCount: 1 };
    if (sql.startsWith('SELECT * FROM employees')) return { rows: [driver], rowCount: 1 };
    if (sql.includes('SELECT COALESCE(sum(amount_minor)')) return { rows: [{ n: '25000000' }], rowCount: 1 };
    if (sql.startsWith('INSERT INTO trips')) return { rows: [{ id: 'trip-1', eta_at: '2026-12-12T00:00:00Z' }], rowCount: 1 };
    return { rows: [], rowCount: 1 };
  });
  const result = await createFleetService({ pool }).dispatch('company-1', 'contract-1', 'truck-1', 'driver-1');

  assert.equal(result.id, 'trip-1');
  const companyLock = pool.calls.find(c => c.sql.startsWith('SELECT id FROM companies'));
  assert.ok(companyLock.sql.endsWith('FOR UPDATE'));
  assert.deepEqual(companyLock.params, ['company-1']);
  const claim = pool.calls.find(c => c.sql.includes('SELECT c.*,r.distance_km'));
  assert.ok(claim.sql.includes("c.deadline_at>now() AND r.active=true"));
  assert.ok(claim.sql.includes("WHERE c.id=$1 AND c.status='available' AND c.deadline_at>now() AND r.active=true FOR UPDATE OF c"));
  const vehicleLock = pool.calls.find(c => c.sql.startsWith('SELECT * FROM vehicles'));
  const driverLock = pool.calls.find(c => c.sql.startsWith('SELECT * FROM employees'));
  assert.ok(vehicleLock.sql.includes('company_id=$2 FOR UPDATE'));
  assert.ok(driverLock.sql.includes("company_id=$2 AND role='driver' FOR UPDATE"));
  assert.ok(pool.calls.some(c => c.sql.startsWith("UPDATE contracts SET status='in_transit'")));
  assert.ok(pool.calls.some(c => c.sql.startsWith("UPDATE vehicles SET status='in_trip'")));
  assert.ok(pool.calls.some(c => c.sql.startsWith("UPDATE employees SET status='working'")));
  const fuel = pool.calls.find(c => c.sql.startsWith('INSERT INTO ledger_entries') && c.sql.includes("'fuel_expense'"));
  assert.deepEqual(fuel.params, ['company-1', -23920, 'trip-1', 'fuel-trip-1']);
  assert.ok(pool.calls.some(c => c.sql === 'COMMIT'));
});

test('dispatch rolls back when the company cannot afford fuel', async () => {
  const pool = makePool(sql => {
    if (sql.startsWith('SELECT id FROM companies')) return { rows: [{ id: 'company-1' }], rowCount: 1 };
    if (sql.includes('SELECT c.*,r.distance_km')) return { rows: [contract], rowCount: 1 };
    if (sql.startsWith('SELECT * FROM vehicles')) return { rows: [vehicle], rowCount: 1 };
    if (sql.startsWith('SELECT * FROM employees')) return { rows: [driver], rowCount: 1 };
    if (sql.includes('SELECT COALESCE(sum(amount_minor)')) return { rows: [{ n: '100' }], rowCount: 1 };
    return { rows: [], rowCount: 1 };
  });

  await assert.rejects(
    createFleetService({ pool }).dispatch('company-1', 'contract-1', 'truck-1', 'driver-1'),
    error => error.code === 'INSUFFICIENT_FUNDS'
  );
  assert.ok(pool.calls.some(c => c.sql === 'ROLLBACK'));
  assert.ok(!pool.calls.some(c => c.sql.startsWith('INSERT INTO trips')));
});

test('dispatch rejects a busy vehicle before creating a trip', async () => {
  const pool = makePool(sql => {
    if (sql.startsWith('SELECT id FROM companies')) return { rows: [{ id: 'company-1' }], rowCount: 1 };
    if (sql.includes('SELECT c.*,r.distance_km')) return { rows: [contract], rowCount: 1 };
    if (sql.startsWith('SELECT * FROM vehicles')) return { rows: [{ ...vehicle, status: 'in_trip' }], rowCount: 1 };
    if (sql.startsWith('SELECT * FROM employees')) return { rows: [driver], rowCount: 1 };
    return { rows: [], rowCount: 1 };
  });

  await assert.rejects(
    createFleetService({ pool }).dispatch('company-1', 'contract-1', 'truck-1', 'driver-1'),
    error => error.code === 'RESOURCE_NOT_READY'
  );
  assert.ok(pool.calls.some(c => c.sql === 'ROLLBACK'));
});

test('world progression updates distance and completes trips from elapsed real time', async () => {
  const pool = makePool(sql => {
    if (sql.includes('SELECT t.id,t.contract_id')) return {
      rows: [
        { id: 'trip-half', contract_id: 'contract-half', vehicle_id: 'truck-half', driver_id: 'driver-half', distance_total_km: 1000, elapsed_seconds: 50, duration_seconds: 100, reward_minor: 5000 },
        { id: 'trip-done', contract_id: 'contract-done', vehicle_id: 'truck-done', driver_id: 'driver-done', distance_total_km: 800, elapsed_seconds: 120, duration_seconds: 100, reward_minor: 9000 }
      ],
      rowCount: 2
    };
    return { rows: [], rowCount: 1 };
  });

  await createFleetService({ pool }).advanceWorld('company-1');

  const distanceUpdate = pool.calls.find(c => c.sql.startsWith('UPDATE trips SET distance_remaining_km='));
  assert.deepEqual(distanceUpdate.params, ['trip-half', 500]);
  assert.ok(pool.calls.some(c => c.sql.includes("UPDATE trips SET status='completed'") && c.params[0] === 'trip-done'));
  assert.ok(pool.calls.some(c => c.sql.includes("UPDATE contracts SET status='completed'") && c.params[0] === 'contract-done'));
  assert.ok(pool.calls.some(c => c.sql.includes("UPDATE vehicles SET status='available'") && c.params[0] === 'truck-done'));
  assert.ok(pool.calls.some(c => c.sql.includes("UPDATE employees SET status='available'") && c.params[0] === 'driver-done'));
  const reward = pool.calls.find(c => c.sql.includes("'contract_reward'"));
  assert.deepEqual(reward.params, ['company-1', 9000, 'trip-done', 'reward-trip-done']);
  assert.match(reward.sql, /ON CONFLICT\(company_id,idempotency_key\) DO NOTHING/);
  assert.ok(pool.calls.some(c => c.sql === 'COMMIT'));
});


test('starter provisioning takes a company-scoped transaction lock before checking starter records', async () => {
  const pool = makePool(sql => {
    if (sql.startsWith('SELECT id FROM branches')) return { rows: [{ id: 'branch-1' }], rowCount: 1 };
    if (sql.startsWith('SELECT count(*)::int AS n FROM vehicles')) return { rows: [{ n: 3 }], rowCount: 1 };
    if (sql.includes("role='driver'")) return { rows: [{ n: 3 }], rowCount: 1 };
    if (sql.startsWith('SELECT count(*)::int AS n FROM ledger_entries')) return { rows: [{ n: 1 }], rowCount: 1 };
    return { rows: [], rowCount: 1 };
  });

  await createFleetService({ pool }).ensureStarter('company-lock-test');

  const lockIndex = pool.calls.findIndex(c => c.sql.includes('pg_advisory_xact_lock(hashtextextended($1, 0))'));
  const branchIndex = pool.calls.findIndex(c => c.sql.startsWith('SELECT id FROM branches'));
  assert.ok(lockIndex > 0, 'company lock must be acquired after BEGIN');
  assert.ok(branchIndex > lockIndex, 'starter checks must run after the lock');
  assert.deepEqual(pool.calls[lockIndex].params, ['company-lock-test']);
  assert.equal(pool.calls[0].sql, 'BEGIN');
  assert.equal(pool.calls.at(-1).sql, 'COMMIT');
});
