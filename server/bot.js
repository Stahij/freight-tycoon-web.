function requireHttpsUrl(value, name) {
  let url;
  try {
    url = new URL(value);
  } catch {
    throw new Error(`${name} must be a valid HTTPS URL.`);
  }
  if (url.protocol !== 'https:') throw new Error(`${name} must use HTTPS.`);
  return url.toString();
}

export function createTelegramBotService({
  token,
  miniAppUrl,
  fetchImpl = fetch
}) {
  if (typeof token !== 'string' || !token.trim()) {
    throw new Error('TELEGRAM_BOT_TOKEN is required.');
  }
  const appUrl = requireHttpsUrl(miniAppUrl, 'TELEGRAM_MINI_APP_URL');

  async function call(method, payload) {
    const response = await fetchImpl(`https://api.telegram.org/bot${token}/${method}`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const result = await response.json();
    if (!response.ok || !result.ok) {
      throw new Error(`Telegram Bot API request failed: ${method}`);
    }
    return result.result;
  }

  return {
    async handleUpdate(update) {
      const message = update?.message;
      const chatId = message?.chat?.id;
      if (chatId === undefined || chatId === null || message?.from?.is_bot) {
        return { handled: false };
      }

      const text = typeof message.text === 'string' ? message.text.trim() : '';
      const command = text.match(/^\/(start|help|app)(?:@[a-zA-Z0-9_]+)?(?:\s|$)/i);
      const reply = command
        ? 'Добро пожаловать в Freight Tycoon! Создайте транспортную компанию, развивайте автопарк и конкурируйте на общем рынке перевозок.'
        : 'Чтобы продолжить игру, нажмите кнопку «Играть» ниже.';

      await call('sendMessage', {
        chat_id: String(chatId),
        text: reply,
        reply_markup: {
          inline_keyboard: [[
            { text: '🚚 Играть', web_app: { url: appUrl } }
          ]]
        }
      });
      return { handled: true };
    },

    async configureMenuButton() {
      return call('setChatMenuButton', {
        menu_button: {
          type: 'web_app',
          text: 'Играть',
          web_app: { url: appUrl }
        }
      });
    },

    async setWebhook(webhookUrl, secretToken) {
      const url = requireHttpsUrl(webhookUrl, 'TELEGRAM_WEBHOOK_URL');
      if (typeof secretToken !== 'string' || !/^[A-Za-z0-9_-]{1,256}$/.test(secretToken)) {
        throw new Error('TELEGRAM_WEBHOOK_SECRET must be 1-256 characters using A-Z, a-z, 0-9, _ or -.');
      }
      return call('setWebhook', {
        url,
        secret_token: secretToken,
        allowed_updates: ['message']
      });
    }
  };
}
