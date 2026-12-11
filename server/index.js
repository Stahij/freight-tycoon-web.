import 'dotenv/config';
import pg from 'pg';
import { createHttpServer } from './app.js';
import { createAuthService } from './auth.js';
import { createCompanyService } from './company.js';
import { createFleetService } from './fleet.js';
import { createTelegramBotService } from './bot.js';

const { Pool } = pg;
const databaseUrl = process.env.DATABASE_URL;

if (!databaseUrl) {
  throw new Error('DATABASE_URL is required to start the Freight Tycoon API.');
}

const pool = new Pool({
  connectionString: databaseUrl,
  max: 10,
  idleTimeoutMillis: 30_000,
  connectionTimeoutMillis: 5_000,
  ssl: process.env.PGSSLMODE === 'require'
    ? { rejectUnauthorized: process.env.PGSSL_REJECT_UNAUTHORIZED !== 'false' }
    : undefined
});

const auth = createAuthService({ pool, botToken: process.env.TELEGRAM_BOT_TOKEN });
const companyService = createCompanyService({ pool });
const fleetService = createFleetService({ pool });
const telegramBot = process.env.TELEGRAM_BOT_TOKEN && process.env.TELEGRAM_MINI_APP_URL
  ? createTelegramBotService({
      token: process.env.TELEGRAM_BOT_TOKEN,
      miniAppUrl: process.env.TELEGRAM_MINI_APP_URL
    })
  : null;

const server = createHttpServer({
  auth,
  companyService,
  fleetService,
  bot: telegramBot,
  webhookSecret: process.env.TELEGRAM_WEBHOOK_SECRET,
  checkDatabase: async () => {
    await pool.query('SELECT 1');
    return true;
  }
});

const port = Number.parseInt(process.env.PORT ?? '3000', 10);
if (!Number.isInteger(port) || port < 1 || port > 65_535) {
  throw new Error('PORT must be a valid TCP port.');
}

server.listen(port, '0.0.0.0', () => {
  console.log(`Freight Tycoon API listening on port ${port}`);
});

async function shutdown(signal) {
  console.log(`Received ${signal}; shutting down.`);
  server.close(async () => {
    await pool.end();
    process.exit(0);
  });
}

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));
