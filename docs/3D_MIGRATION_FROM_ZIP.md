# 3D migration from the "Дальнобойщики: Транспортная компания" ZIP

## Scope boundary

- The Android ServerHost app and its hosting path are out of scope.
- Do not change `android/`, ServerHost service code, hosting scripts, Cloudflare Tunnel setup, ports, or deployment configuration as part of the game migration.
- This branch is based on `main`; `main` remains untouched until the game migration is implemented and checked.

## Source archive inventory

The ZIP contains:
- React 18 + TypeScript + Vite client (`frontend/`).
- FastAPI + Pydantic + WebSocket service (`backend/app/`).
- aiogram Telegram bot and Redis Pub/Sub notifier (`bot/`).
- Game rules for trucks, drivers, contracts, trips, fuel, wear, breakdowns, rescue, repair, and completion.

The archive does **not** contain a 3D renderer, Three.js/Babylon.js dependency, 3D models, textures, or scene assets. Its React screen is a 2D dispatcher interface. A separate 3D presentation layer must be implemented.

## Integration strategy

1. Preserve the current ServerHost and its hosting/deployment path unchanged.
2. Use the ZIP as the source of game-domain behavior and dispatcher UI structure, not as a drop-in replacement for the repository.
3. Adopt React + TypeScript + Vite for the game client and add a dedicated 3D scene layer (Three.js) for the world/map, trucks, depots, and route presentation.
4. Keep the existing Node.js API + PostgreSQL architecture as the authoritative production backend. Port the ZIP's game rules into domain modules and persist state in PostgreSQL; do not introduce a second in-memory source of truth.
5. Preserve the existing Telegram integration. Port useful bot flows/notification semantics; do not run a second competing bot process or expose credentials.
6. Keep the ZIP's FastAPI implementation as a reference implementation until parity tests exist. Do not silently make it a second production backend. Redis Pub/Sub remains optional infrastructure, not a prerequisite, unless a measured need justifies it.
7. Integrate in slices: domain model and tests; API and persistence; React shell; 3D scene; Telegram notifications; then mobile performance and hosting smoke tests.

## Domain features to carry forward

- Truck fleet and regional truck specifications.
- Drivers, skills, fatigue, and salaries.
- Contracts, routes, cargo, tonnage, deadlines, and rewards.
- Trip progression and time compression.
- Fuel consumption and vehicle wear.
- Breakdown severity, owned rescue vehicles, external rescue, and repair.
- Events for trip completion, breakdowns, and rescue completion.

## Safety and compatibility

- Never commit a real `.env`, bot token, database password, or Redis credential.
- Keep the current production data model and migrations backward-compatible.
- Do not merge this branch into `main` until CI and game/hosting regression checks pass.

## Product specification: TMA Multiplayer Edition

This section records the user's product brief as supplied on 2026-12-11. It is a target design specification, not a statement that these systems are already implemented.

### 1. Game loop and time

- **Time management:** continuous real-time simulation at real-world speed only. No player controls for accelerating, slowing, pausing, or manually advancing time. The server calculates trip progress from persisted `started_at` and `eta_at` timestamps; remaining distance decreases automatically. Progress continues while the Mini App is minimized or closed and is reconciled when the player returns. The 3D client interpolates truck position continuously from those server timestamps instead of moving trucks in visible jumps. The first city selector filters visible trucks to trips whose origin or destination matches the selected city; this is an endpoint filter on the prototype depot scene, not yet a navigable Eurasian map or route-specific city rendering.
- **Finances:** starting capital; daily recurring expenses for salaries, leasing/loans, and taxes; penalties for late delivery or damaged cargo.
- **Reputation:** score from 0 to 100%. Increase for on-time deliveries and decrease for missed deadlines. Reputation unlocks Premium and Special Cargo contract classes.

### 2. Core modules from the original game

#### Freight exchange

Generate orders with:
- Origin and destination.
- Required body/trailer type: tarpaulin, refrigerated, tanker, oversized.
- Weight and volume.
- Deadline/timer.
- Payment and penalty for non-performance.

#### Fleet

- Buy tractors and trailers separately, or complete trucks as a starter option.
- Vehicle attributes: speed, fuel consumption, payload capacity, condition/wear percentage.

#### Personnel

- Hire drivers with Speed, Carefulness, and Endurance skills.
- Track driver fatigue; drivers need rest at parking areas or a crew change.

#### Office progression

| Tier | Office | Fleet limit | Unlocks |
|---|---|---:|---|
| 1 | Small room | 3 vehicles | Basic contracts and manual trip assignment |
| 2 | Medium office | 15 vehicles | Dispatcher for automatic freight search; bank loans |
| 3 | Business center | Unlimited | Branches in other cities; large tenders |

### 3. Format, world, and time

- **Platform:** Telegram Mini App, strictly landscape orientation.
- **Visual style:** isometric / 2.5D world with modeled cities, road network, and moving trucks.
- **World map:** a persistent Eurasian continent map, including Moscow, Samara, Yekaterinburg, Kyiv, Gomel, cities in Kazakhstan, Siberia, and Europe.
- **Multiplayer:** one persistent shared server for all players.
- **Trip timing:** calculate delivery duration dynamically in real time from actual route distance between cities.

### 4. Contracts and competition

- **Local freight generation:** each city contains customer businesses with their own cargo pools, such as fuel stations, supermarkets, banks, and industrial depots.
- **Shared competition:** players present in a city see the same available orders from its businesses. The first player to claim a profitable order gets it.
- **Social systems:** global Eurasian logistics-company rankings by capital, reputation, and tonnage.
- **Alliances/holdings:** players can form groups and cooperate on major tenders.

### 5. Headquarters, branches, and infrastructure

- **Headquarters and branches:** players open branches to operate in other cities and access local customer orders. Office tiers progress from a starter location to a large center with dispatchers.
- **Player-built facilities:** build and upgrade garages, parking lots, owned service stations, and fuel stations at the headquarters and each branch.
- **B2B services for other players:**
  - Passing trucks may use another player's service station or fuel station.
  - Without an agreement, service is charged at the standard tariff and generates income for the owner.
  - With a service contract between players, service is provided at a discounted cost-based rate as a mutually beneficial route partnership.

### 6. Vehicles, crews, and road events

- **Complete vehicle types:** buy ready-to-operate vehicles suited to cargo/customer types: vans, refrigerated trucks, tankers for fuel stations, armored trucks for banks, flatbeds and heavy-haul trucks for industrial depots.
- **Two-driver crews:** assign two drivers to one truck for alternating shifts and fewer rest-related delays on long cross-continent routes.
- **Driver attributes:** Speed, Carefulness, Endurance, plus fatigue.
- **Road events:** keep the event set moderate: wear-related breakdowns, occasional fines, and weather-related slowdowns.
- **Mobile repair crews:** when a truck breaks down on the road, dispatch an owned mobile repair crew automatically.
- **Crew shortage and Telegram alerts:** if several trucks break down and available crews are insufficient, notify the player through the existing Telegram bot when the last truck's expected wait exceeds five minutes. The player can then hire an external tow/recovery service, redirect a crew, or purchase another repair slot.

### 7. Finance model

- Starting capital.
- Bank loans.
- Cargo insurance.
- Daily recurring expenses: driver and repair-crew salaries, office/branch upkeep, and taxes.
- Penalties for late deliveries and damaged cargo (as described in the game-loop section).

### 8. Product constraints and implementation notes

- The landscape-only Telegram Mini App requirement is part of the target product brief and needs a device/browser compatibility check before implementation.
- Offline progress must be calculated server-side from persisted timestamps; the client must not be the authority for elapsed time, money, or trip completion.
- Shared city order pools and first-claim-wins behavior require transactional server-side reservation to prevent two players from claiming the same order.
- The single shared world requires persistent server state and a clear simulation tick/offline reconciliation strategy.
- Telegram alerts should extend the existing bot integration; do not create a duplicate bot.
- The brief does not yet define detailed balancing values, exact route-distance data sources, insurance terms, loan interest/repayment schedules, or alliance governance. These remain design decisions.

## Current migration checkpoint (2026-12-11)

### Completed
- Created isolated branch `freight-tycoon-3d-migration` from `main`; no changes have been merged to `main`.
- Added a standalone React 18 + TypeScript + Vite client under `game3d/`.
- Added a Three.js depot/road scene with low-poly trucks, lighting, shadows, responsive sizing, and live truck positioning from trip progress.
- Added a first-pass server-persisted fleet service in `server/fleet.js`, using existing PostgreSQL tables rather than a parallel FastAPI store.
- Added world seed migration `003_freight_world_seed.sql` for initial cities, routes, and contracts.
- Added authenticated API endpoints for game state, dispatching a contract, and advancing the world.
- Added starter company provisioning for a depot, three trucks, three drivers, and starting capital.
- Added CI build coverage for the 3D client and upload of a 14-day preview artifact.
- CI run `48700884014` completed the existing checks, tests, root build, and 3D client build successfully; preview artifact `freight-tycoon-3d-preview` was uploaded.

### Verified facts
- Root Node project checks/build/tests passed in CI.
- The new React/Three.js client compiles in CI.
- The initial 3D client artifact is available from that CI run.
- The server migration, SQL behavior against the configured PostgreSQL instance, Telegram-authenticated play, and real trip lifecycle have not yet been smoke-tested against a live database.
- The 3D client is currently a first playable slice, not a finished recreation of the original game. It does not yet include full breakdown/rescue/repair, staff management, a navigable city camera/map, city-specific route rendering, or polished 3D assets.

### Remaining work
1. Verify the latest branch head CI after the final migration SQL adjustment.
2. Add focused tests for the fleet service and dispatch/tick API behavior.
3. Run migrations and smoke tests against the configured staging database without touching ServerHost.
4. Complete trip state synchronization, contract rewards, vehicle wear, breakdown/rescue/repair, and driver fatigue/salary systems.
5. Complete 3D map/camera interactions and mobile performance tuning.
6. Implement the product brief: shared persistent Eurasian world, real-time-only offline progress, economy/reputation, city-based competitive freight exchange, office tiers/branches/buildable facilities, paired crews, B2B service agreements, repair-crew dispatch and Telegram alerts.
7. Run a hosting/Telegram regression check before proposing a merge to `main`.

### Next concrete step
- Validate the latest branch head and then add service-level tests for dispatch and world progression before attempting any deployment or merge.

## Latest checkpoint (2026-12-11, city view slice)

- Added origin and destination fields to the client active-trip model and mapped them from the server response.
- Added a city selector to the 3D scene; it filters truck visibility to active trips connected to the selected city. Trips remain server-driven and continue progressing regardless of the selected view.
- This is a first endpoint-based viewing filter on the existing prototype scene. It does not yet provide a real geographic camera, intermediate route stops, or a full city/map model.
- CI run #255 (`48714062060`) passed on commit `fd968e93581832e7c04f69da755c7ae697c95e99`. Earlier run #254 failed at the 3D build; the latest run is the successful verification.
- CI run #263 (`48715210509`) passed on commit `0e8fe80a74853edc952cb48f3012019709b41360`; root checks/build, all 33 existing tests, 3D build, and preview artifact upload succeeded.
- Added a company-scoped PostgreSQL advisory transaction lock to starter provisioning to prevent concurrent first-load requests from duplicating the starter branch/fleet/drivers.
- Added `tests/fleet-service.test.js` with mock-PostgreSQL coverage for successful dispatch, insufficient-funds rollback, busy-vehicle rejection, elapsed-time distance progression, completion state updates, and idempotent reward insertion. CI run #266 (`48716473279`) included the new service tests and passed: all 37 tests, root checks/build, 3D client build, and preview artifact upload succeeded.
- Next: add service-level concurrency coverage for first-time company provisioning and concurrent contract claims, then inspect and harden real staging behavior before any deployment.


## Concurrency hardening checkpoint (2026-12-11)

### Verified in repository source
- Starter provisioning runs inside a transaction and acquires a company-scoped PostgreSQL advisory transaction lock before checking/creating the branch, vehicles, drivers, and starter ledger entry.
- Contract dispatch selects only an `available` contract and locks its row with `FOR UPDATE OF c` before reserving the vehicle and driver.
- Vehicle and driver rows are also selected with `FOR UPDATE` and constrained by the same company ID; driver selection additionally requires role `driver`.
- The schema enforces `UNIQUE (contract_id)` on trips, `UNIQUE (company_id, idempotency_key)` on ledger entries, and `UNIQUE (company_id, city_id)` on branches.
- These are source-level guarantees. They do not substitute for a real multi-connection PostgreSQL race test on staging.

### Added
- Service tests now assert the company-scoped advisory lock is acquired after `BEGIN` and before starter-record checks.
- Dispatch tests now assert the available-contract row lock and company-scoped vehicle/driver row locks are present.

### Remaining risks / next work
- CI run #271 (`48717137017`) passed after correcting an overly strict test assertion: all 38 tests passed, root checks/build passed, the 3D client build passed, and the preview artifact upload succeeded.
- Add a real PostgreSQL integration test that races two independent transactions for one contract and one first-time company provision.
- Review and correct economy/time semantics before adding more game features. In particular, the initial schema still contains a legacy `world_state.game_minutes_per_real_minute = 10` setting; the product brief requires real-time x1 and this legacy field must not be used to accelerate trip simulation.
- Continue with the geographic world model only after the persistence and trip lifecycle invariants are hardened.


### Latest verification
- Test commit: `476da8d9883fc4e943339c8a594548fe0a1f8a9f`.
- CI run #271 (`48717137017`): success.
- Verified test result: 38 passed, 0 failed.
- Root checks/build, 3D client build, and preview artifact upload all succeeded.


## Real-time and dispatch safety checkpoint (2026-12-11)

### Source review
- The active trip progression in `server/fleet.js` derives progress from PostgreSQL `now()`, `started_at`, and `eta_at`; it does not read `world_state.game_minutes_per_real_minute`.
- Route seed ETAs are derived from distance at a nominal 65 km/h. This is a real elapsed-time duration, not a game-time multiplier.
- The legacy world clock column was still created with a default of 10. Added migration `004_realtime_x1.sql` to change its default to 1 and normalize any existing row to 1. The active trip service remains timestamp-based.
- Found a dispatch economy race: two simultaneous dispatches for different trucks could each read the same ledger balance before charging fuel. Dispatch now locks the owning company row (`SELECT ... FOR UPDATE`) before checking the contract/resources/balance, serializing balance checks for that company.
- Dispatch now refuses expired contracts and inactive routes in the same locked contract query.
- Company-scoped vehicle and driver locks, contract row lock, unique trip-per-contract constraint, and ledger idempotency remain in place.

### Verification
- CI run #276 (`48718198997`) passed after updating service mocks for the new company lock and route/deadline predicates.
- All 38 tests passed; root checks/build, 3D client build, and preview artifact upload passed.
- This is code/CI verification only. Migration `004_realtime_x1.sql` has not yet been applied to a staging database, and no real multi-connection PostgreSQL race test has been run.

### Remaining work
1. Verify migration ordering and apply migrations on a staging database only after staging connection/configuration is explicitly identified; do not touch ServerHost or production.
2. Add a real PostgreSQL integration test for concurrent dispatch balance checks, contract claims, and first-time starter provisioning.
3. Review the trip lifecycle for overdue contracts, failure/penalty handling, and resource recovery.
4. Proceed to geographic route/city data and the original game's isometric world after persistence invariants are proven.


## Unified main checkpoint (2026-12-11)

### Completed
- Pull request #1 merged successfully: `freight-tycoon-3d-migration` -> `main`.
- Merge commit: `dfafcd8bded5f584834f3a734b24f1498006da60`.
- The merge brought 65 commits / 21 changed files into the unified main branch.
- The source prototype branch `freight-tycoon-3d-migration` is retained as a reference/source box.
- The separate `serverhost/android-hosting` branch remains unchanged at `fcad38479948beba7bb4ec213e5235a6ded0ce13`.
- No hosting provider, external runtime, database, Android ServerHost code, hosting script, port, or Cloudflare Tunnel setting was changed as part of this merge.
- Latest pre-merge CI for the integrated head passed: 38 tests, root checks/build, and 3D client build.

### Current source-of-truth rule
- `main` is the unified active game code line.
- Separate prototype branches and source archives are reference material. Extract useful features/assets/code from them into `main); do not develop a disconnected replacement game in a new branch.
- Preserve the existing self-hosted ServerHost path. Do not introduce or configure alternative hosting infrastructure unless the user explicitly changes this instruction.

### Remaining work / next concrete step
1. Reconcile the existing self-hosted runtime with the unified `main` code by inspecting its actual deployment path and current configuration read-only.
2. Confirm the live PostgreSQL connection target and migration state before running any migration. Never infer the target from unrelated cloud projects.
3. Run a safe smoke test through the existing host without modifying ServerHost or tunnel configuration.
4. Continue game implementation in `main): full route/city world, real-time trip lifecycle hardening, contract market, fleet/personnel/economy, breakdown/rescue/repair, and the original game's isometric visual direction.
