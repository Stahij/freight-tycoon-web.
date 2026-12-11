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
- The 3D client is currently a first playable slice, not a finished recreation of the original game. It does not yet include full breakdown/rescue/repair, staff management, map navigation, persistent realtime world ticking, or polished 3D assets.

### Remaining work
1. Verify the latest branch head CI after the final migration SQL adjustment.
2. Add focused tests for the fleet service and dispatch/tick API behavior.
3. Run migrations and smoke tests against the configured staging database without touching ServerHost.
4. Complete trip state synchronization, contract rewards, vehicle wear, breakdown/rescue/repair, and driver fatigue/salary systems.
5. Complete 3D map/camera interactions and mobile performance tuning.
6. Run a hosting/Telegram regression check before proposing a merge to `main`.

### Next concrete step
- Validate the latest branch head and then add service-level tests for dispatch and world progression before attempting any deployment or merge.
