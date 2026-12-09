# Freight Tycoon Web — prototype 0.2.0

Browser-first responsive prototype plus the first server foundation for the multiplayer game.

## Project documents
- [Game Design](docs/GAME_DESIGN.md) — game vision, market, company structure, gameplay loop and hybrid time model.
- [Architecture](docs/ARCHITECTURE.md) — backend, PostgreSQL, domain modules, API, economy and world processing.
- [Roadmap](docs/ROADMAP.md) — implementation stages and acceptance criteria.
- [Technical audit](docs/technical-audit.md) — risks identified in the original specification.

## Current browser prototype
- Responsive company dashboard.
- Sample freight contracts with route distance, deadlines, payouts and estimated variable costs.
- Starter truck and driver.
- Day-by-day local simulation.
- Local browser save/load via localStorage.

The browser prototype is still a local single-player demo. It is not yet connected to the API.

## Server foundation

The repository now includes a minimal Node.js HTTP API, PostgreSQL connection pool, transactional migration runner and initial relational schema.

Requirements: Node.js 20+ and PostgreSQL 13+.

1. Install dependencies: `npm install`.
2. Copy `.env.example` to `.env` and set `DATABASE_URL`.
3. Apply the initial schema: `npm run db:migrate`.
4. Start the API: `npm start`.

The API listens on port 3000 by default. Set `PORT` to change it.

Health endpoints:
- `GET /health/live` — process liveness.
- `GET /health/ready` — checks PostgreSQL connectivity.

For managed PostgreSQL providers that require TLS, set `PGSSLMODE=require`. Only set `PGSSL_REJECT_UNAUTHORIZED=false` when the provider explicitly requires disabling certificate verification.

The initial migration creates identity, company, branch, business-unit, city, route, fleet, workforce, contract, trip, ledger and world-clock tables. No registration, gameplay or multiplayer API endpoints are exposed yet.

## Development checks

```sh
npm run check
npm run build
npm test
```

## Important limitations

The current browser UI still uses localStorage and its original day-by-day simulation. The server foundation is separate and does not yet control player state. Authentication, company creation, live market, server-side trip processing and hybrid-time worker remain future implementation steps.

GitHub Pages can host the static browser prototype; it cannot host the Node.js API process or PostgreSQL database.
