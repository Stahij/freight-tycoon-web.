import { access } from 'node:fs/promises';

const required = [
  'index.html',
  'styles.css',
  'miniapp.html',
  'miniapp.css',
  'src/app.js',
  'src/game.js',
  'src/miniapp.js',
  'manifest.webmanifest',
  'sw.js',
  'server/app.js',
  'server/auth.js',
  'server/company.js',
  'server/fleet.js',
  'server/telegram.js',
  'server/bot.js',
  'scripts/configure-telegram.js',
  'server/index.js',
  'server/migrate.js',
  'migrations/001_initial_schema.sql',
  'migrations/002_telegram_auth.sql',
  'migrations/003_freight_world_seed.sql'
];

for (const file of required) await access(new URL(`../${file}`, import.meta.url));
console.log(`Build check passed: ${required.length} required application and server files found.`);
