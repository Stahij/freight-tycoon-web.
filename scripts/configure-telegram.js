import 'dotenv/config';
import { createTelegramBotService } from '../server/bot.js';

const { TELEGRAM_BOT_TOKEN, TELEGRAM_MINI_APP_URL, TELEGRAM_WEBHOOK_URL, TELEGRAM_WEBHOOK_SECRET } = process.env;
if (!TELEGRAM_BOT_TOKEN || !TELEGRAM_MINI_APP_URL || !TELEGRAM_WEBHOOK_URL || !TELEGRAM_WEBHOOK_SECRET) {
  throw new Error('Set TELEGRAM_BOT_TOKEN, TELEGRAM_MINI_APP_URL, TELEGRAM_WEBHOOK_URL and TELEGRAM_WEBHOOK_SECRET before configuring the bot.');
}

const bot = createTelegramBotService({
  token: TELEGRAM_BOT_TOKEN,
  miniAppUrl: TELEGRAM_MINI_APP_URL
});

await bot.configureMenuButton();
console.log('Telegram bot menu button configured.');

await bot.setWebhook(TELEGRAM_WEBHOOK_URL, TELEGRAM_WEBHOOK_SECRET);
console.log('Telegram webhook configured.');
