import test from 'node:test';
import assert from 'node:assert/strict';
import {
  INITIAL_FLEET, INITIAL_DRIVERS, INITIAL_CONTRACTS, estimateFuelCost,
  estimateTripDurationHours, canAssignTrip, createTrip, applyBreakdown, calculateWear
} from '../src/domain/fleet.js';

test('ZIP fleet and company resources are represented as domain data', () => {
  assert.equal(INITIAL_FLEET.length, 3);
  assert.equal(INITIAL_DRIVERS.length, 3);
  assert.equal(INITIAL_CONTRACTS.length, 4);
  assert.ok(INITIAL_FLEET.some((truck) => truck.name === 'КамАЗ-54115'));
});

test('trip estimates use truck fuel consumption and speed', () => {
  const truck = INITIAL_FLEET[0];
  const contract = INITIAL_CONTRACTS[0];
  assert.equal(estimateFuelCost(contract, truck), 267);
  assert.equal(estimateTripDurationHours(contract, truck), 8.3);
});

test('trip assignment checks capacity, status, and available funds', () => {
  const args = { contract: INITIAL_CONTRACTS[0], truck: INITIAL_FLEET[0], driver: INITIAL_DRIVERS[0], balance: 10000 };
  assert.equal(canAssignTrip(args).ok, true);
  assert.equal(canAssignTrip({ ...args, balance: 1 }).reason, 'INSUFFICIENT_FUEL_FUNDS');
  assert.equal(canAssignTrip({ ...args, truck: { ...args.truck, maxTons: 5 } }).reason, 'CAPACITY_TOO_LOW');
  assert.equal(canAssignTrip({ ...args, driver: { ...args.driver, status: 'IN_TRANSIT' } }).reason, 'RESOURCE_BUSY');
});

test('creating a trip reserves truck and driver and deducts fuel cost', () => {
  const result = createTrip({ id: 'trip-test', contract: INITIAL_CONTRACTS[0], truck: INITIAL_FLEET[0], driver: INITIAL_DRIVERS[0], balance: 10000, now: 1234 });
  assert.equal(result.ok, true);
  assert.equal(result.balance, 9733);
  assert.equal(result.truck.status, 'IN_TRANSIT');
  assert.equal(result.driver.status, 'IN_TRANSIT');
  assert.equal(result.trip.startedAt, 1234);
});

test('breakdown severity updates trip and truck state', () => {
  const trip = { id: 'trip-test', status: 'ACTIVE', breakdown: 'NONE', rescueMode: 'NONE', rescueProgress: 0 };
  const result = applyBreakdown(trip, INITIAL_FLEET[0], 'LEVEL_3');
  assert.equal(result.trip.breakdown, 'LEVEL_3');
  assert.equal(result.truck.status, 'BROKEN_CRITICAL');
  assert.equal(result.truck.engineCond, 28);
});

test('vehicle wear is deterministic and never drops below minimum condition', () => {
  const worn = calculateWear({ ...INITIAL_FLEET[0], engineCond: 15, chassisCond: 90, tiresCond: 90 }, 10000);
  assert.equal(worn.engineCond, 15);
  assert.equal(worn.chassisCond, 65);
  assert.equal(worn.tiresCond, 60);
});
