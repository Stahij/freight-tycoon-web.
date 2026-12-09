# Freight Tycoon — Telegram Mini App game

A multiplayer logistics business simulator designed to run inside Telegram. The Telegram Bot is the entry point and notification channel; the Telegram Mini App is the primary game client.

## Project documents
- [Game Design](docs/GAME_DESIGN.md) — game vision, market, company structure, gameplay loop and hybrid time model.
- [Architecture](docs/ARCHITECTURE.md) — Telegram integration, backend, PostgreSQL, domain modules, API and economy.
- [Roadmap](docs/ROADMAP.md) — implementation stages and acceptance criteria.
- [Technical audit](docs/technical-audit.md) — risks identified in the original prototype.

## Current implementation status

### Browser prototype
The original responsive dashboard at `index.html` remains available as a local single-player prototype:
- company dashboard and sample freight contracts;
- starter truck and driver;
- local day-by-day simulation;
- localStorage save/load.

It is not the production multiplayer client and is not yet connected to the server API.

### Node.js API and Telegram authentication
The repository includes:
- Node.js HTTP API and PostgreSQL connection pool;
- ordered SQL migration runner;
- Telegram Mini App initData HMAC-SHA-256 verification with auth_date freshness check;
- player profile upsert by unique Telegram user ID;
- random server-side session tokens, storing only their SHA-256 hashes in PostgreSQL;
- HttpOnly SameSite=Lax session cookies, Secure in production;
- endpoints: `POST /api/auth/telegram`, `GET /api/me`, `POST /api/auth/logout`, `POST /api/companies`, `GET /api/company`;
- health endpoints: `GET /health/live`, `GET /health/ready`;
- Telegram bot `/start`, `/help`, `/app` launch flow and inline Mini App button;
- protected webhook `POST /api/telegram/webhook` with Telegram secret-token header;
- bot setup script `npm run telegram:configure` to configure the bot menu button and webhook.

Supabase PostgreSQL project is provisioned. Migrations 001 and 002 are applied. The Node.js process has not yet been connected to the live database because `DATABASE_URL` is not configured in a backend runtime. The new Mini App is served by the same Node.js origin at `/`.

## Local development

Requirements: Node.js 20+ and PostgreSQL.

1. Install dependencies: `npm install`.
2. Copy `.env.example` to `.env`.
3. Set `DATABASE_URL`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_MINI_APP_URL`, `TELEGRAM_WEBHOOK_URL` and `TELEGRAM_WEBHOOK_SECRET` in the private environment. Never commit real secrets or send the bot token in chat.
4. Run pending migrations: `npm run db:migrate`.
5. Configure the Telegram bot menu button and webhook: `npm run telegram:configure` (after the public HTTPS URLs are live).\n6. Start the API: `npm start`.

The API listens on port 3000 by default. Set `PORT` to change it. For providers that require TLS, set `PGSSLMODE=require`.

## Development checks

```sh
npm run check
npm run build
npm test
```

GitHub Actions runs these checks on pushes and pull requests.

## Important limitations

Telegram authentication is implemented and tested in CI, but real Telegram login still requires a BotFather token and a deployed backend connected to PostgreSQL. The bot service and its launch flow are implemented, but real BotFather setup, production deployment and live Telegram login remain pending. Server-side gameplay, live market and hybrid-time worker are also pending. The Mini App client and company onboarding screen are implemented and connected to the API, but production credentials and hosting are not configured.

The Node.js server serves the Mini App and API from the same origin so the HttpOnly session cookie works without a broad CORS policy. Configure that origin with HTTPS before connecting it to BotFather. GitHub Pages can host static files only; it cannot run the Node.js API or PostgreSQL.
