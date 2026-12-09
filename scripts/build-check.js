import { access } from 'node:fs/promises';

const required = [
  'index.html',
  'styles.css',
  'src/app.js',
  'src/game.js',
  'manifest.webmanifest',
  'sw.js',
  'server/app.js',
  'server/index.js',
  'server/migrate.js',
  'migrations/001_initial_schema.sql'
];

for (const file of required) await access(new URL(`../${file}`, import.meta.url));
console.log(`Build check passed: ${required.length} required application and server files found.`);
