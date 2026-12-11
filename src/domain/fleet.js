export const BREAKDOWN = Object.freeze({ NONE: 'NONE', LEVEL_2: 'LEVEL_2', LEVEL_3: 'LEVEL_3' });
export const RESCUE = Object.freeze({ NONE: 'NONE', OWN_UNIT: 'OWN_UNIT', EXTERNAL: 'EXTERNAL' });

export const INITIAL_FLEET = Object.freeze([
  { id: 'truck-kamaz-54115', name: 'КамАЗ-54115', region: 'СНГ', maxTons: 24, speedKmh: 82, fuelPer100km: 34, engineCond: 91, chassisCond: 84, tiresCond: 78, status: 'IDLE' },
  { id: 'truck-daf-xf105', name: 'DAF XF 105', region: 'Европа', maxTons: 26, speedKmh: 90, fuelPer100km: 28, engineCond: 95, chassisCond: 92, tiresCond: 89, status: 'IDLE' },
  { id: 'truck-kenworth-w900', name: 'Kenworth W900', region: 'США', maxTons: 38, speedKmh: 96, fuelPer100km: 38, engineCond: 72, chassisCond: 64, tiresCond: 59, status: 'IDLE' }
]);

export const INITIAL_DRIVERS = Object.freeze([
  { id: 'driver-gromov', name: 'А. Громов', category: 'E', skill: 84, fatigue: 18, dailySalary: 140, status: 'AVAILABLE' },
  { id: 'driver-weber', name: 'М. Вебер', category: 'E', skill: 79, fatigue: 24, dailySalary: 165, status: 'AVAILABLE' },
  { id: 'driver-saveliev', name: 'В. Савельев', category: 'E', skill: 91, fatigue: 35, dailySalary: 175, status: 'AVAILABLE' }
]);

export const INITIAL_CONTRACTS = Object.freeze([
  { id: 'contract-kst-ast', origin: 'Костанай', destination: 'Астана', distanceKm: 680, cargo: 'Зерно / Мука', tons: 20, reward: 14800, deadlineHours: 14 },
  { id: 'contract-kst-mow', origin: 'Костанай', destination: 'Москва', distanceKm: 1980, cargo: 'Металлопрокат', tons: 24, reward: 34500, deadlineHours: 36 },
  { id: 'contract-ber-rot', origin: 'Берлин', destination: 'Роттердам', distanceKm: 660, cargo: 'Электроника', tons: 18, reward: 19200, deadlineHours: 12 },
  { id: 'contract-sha-ala', origin: 'Шанхай', destination: 'Алматы', distanceKm: 4650, cargo: 'Контейнеры TIR', tons: 32, reward: 78000, deadlineHours: 72 }
]);

export function estimateFuelCost(contract, truck, pricePerLitre = 1) {
  if (!contract || !truck || contract.distanceKm <= 0 || truck.fuelPer100km <= 0 || pricePerLitre < 0) {
    throw new TypeError('Invalid contract, truck, or fuel price.');
  }
  return Math.ceil((contract.distanceKm / 100) * truck.fuelPer100km * pricePerLitre * 1.15);
}

export function estimateTripDurationHours(contract, truck) {
  if (!contract || !truck || contract.distanceKm <= 0 || truck.speedKmh <= 0) {
    throw new TypeError('Invalid contract or truck.');
  }
  return Number((contract.distanceKm / truck.speedKmh).toFixed(1));
}

export function canAssignTrip({ contract, truck, driver, balance, fuelPrice = 1 }) {
  if (!contract || !truck || !driver) return { ok: false, reason: 'MISSING_RESOURCE' };
  if (truck.status !== 'IDLE' || driver.status !== 'AVAILABLE') return { ok: false, reason: 'RESOURCE_BUSY' };
  if (truck.maxTons < contract.tons) return { ok: false, reason: 'CAPACITY_TOO_LOW' };
  if (Math.min(truck.engineCond, truck.chassisCond, truck.tiresCond) < 15) return { ok: false, reason: 'TRUCK_NEEDS_REPAIR' };
  const fuelCost = estimateFuelCost(contract, truck, fuelPrice);
  if (balance < fuelCost) return { ok: false, reason: 'INSUFFICIENT_FUEL_FUNDS', fuelCost };
  return { ok: true, fuelCost, etaHours: estimateTripDurationHours(contract, truck) };
}

export function createTrip({ id, contract, truck, driver, balance, fuelPrice = 1, now = Date.now() }) {
  const validation = canAssignTrip({ contract, truck, driver, balance, fuelPrice });
  if (!validation.ok) return validation;
  return {
    ok: true,
    balance: balance - validation.fuelCost,
    truck: { ...truck, status: 'IN_TRANSIT' },
    driver: { ...driver, status: 'IN_TRANSIT' },
    trip: {
      id, contractId: contract.id, truckId: truck.id, driverId: driver.id,
      distanceKm: contract.distanceKm, progress: 0, etaHours: validation.etaHours,
      startedAt: now, breakdown: BREAKDOWN.NONE, rescueMode: RESCUE.NONE, rescueProgress: 0, status: 'ACTIVE'
    }
  };
}

export function applyBreakdown(trip, truck, severity) {
  if (!trip || !truck || ![BREAKDOWN.LEVEL_2, BREAKDOWN.LEVEL_3].includes(severity) || trip.status !== 'ACTIVE') {
    throw new TypeError('Invalid active trip or breakdown severity.');
  }
  return {
    trip: { ...trip, breakdown: severity, rescueMode: RESCUE.NONE, rescueProgress: 0 },
    truck: { ...truck, status: severity === BREAKDOWN.LEVEL_2 ? 'BROKEN_MEDIUM' : 'BROKEN_CRITICAL', engineCond: severity === BREAKDOWN.LEVEL_3 ? Math.min(truck.engineCond, 28) : Math.min(truck.engineCond, 55) }
  };
}

export function calculateWear(truck, distanceKm) {
  if (!truck || !Number.isFinite(distanceKm) || distanceKm < 0) throw new TypeError('Invalid truck or distance.');
  return {
    ...truck,
    engineCond: Math.max(15, truck.engineCond - distanceKm * 0.002),
    chassisCond: Math.max(15, truck.chassisCond - distanceKm * 0.0025),
    tiresCond: Math.max(15, truck.tiresCond - distanceKm * 0.003)
  };
}
