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
