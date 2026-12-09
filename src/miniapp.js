const tg = window.Telegram?.WebApp ?? null;
const $ = (selector) => document.querySelector(selector);

tg?.ready();
tg?.expand();

function applyTelegramTheme() {
  if (!tg?.themeParams) return;
  const map = {
    '--tg-theme-bg-color': tg.themeParams.bg_color,
    '--tg-theme-secondary-bg-color': tg.themeParams.secondary_bg_color,
    '--tg-theme-text-color': tg.themeParams.text_color,
    '--tg-theme-hint-color': tg.themeParams.hint_color,
    '--tg-theme-button-color': tg.themeParams.button_color,
    '--tg-theme-button-text-color': tg.themeParams.button_text_color
  };
  for (const [key, value] of Object.entries(map)) {
    if (typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value)) {
      document.documentElement.style.setProperty(key, value);
    }
  }
  if (tg.colorScheme === 'light') document.documentElement.style.colorScheme = 'light';
}
applyTelegramTheme();
tg?.onEvent?.('themeChanged', applyTelegramTheme);

function show(view) {
  for (const id of ['loading-view', 'telegram-view', 'error-view', 'onboarding-view', 'company-view']) {
    const element = document.getElementById(id);
    element.hidden = id !== view;
  }
}

function setNotice(title, message) {
  $('#error-title').textContent = title;
  $('#error-message').textContent = message;
}

async function api(path, options = {}) {
  const response = await fetch(path, {
    ...options,
    credentials: 'same-origin',
    cache: 'no-store',
    headers: {
      ...(options.body ? { 'content-type': 'application/json' } : {}),
      ...options.headers
    }
  });
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) {
    const error = new Error(payload.error || 'request_failed');
    error.status = response.status;
    throw error;
  }
  return payload;
}

function showCompany(company, user) {
  const name = user.firstName ? `, ${user.firstName}` : '';
  $('#ready-player-name').textContent = name;
  $('#ready-company-name').textContent = company.name;
  $('#company-reputation').textContent = String(company.reputation ?? '—');
  show('company-view');
}

async function loadPlayer() {
  show('loading-view');
  try {
    if (tg?.initData) {
      await api('/api/auth/telegram', {
        method: 'POST',
        body: JSON.stringify({ initData: tg.initData })
      });
    }

    const { user } = await api('/api/me');
    const name = user.firstName ? `, ${user.firstName}` : '';
    $('#player-name').textContent = name;

    try {
      const { company } = await api('/api/company');
      showCompany(company, user);
    } catch (error) {
      if (error.status === 404) {
        show('onboarding-view');
        $('#company-name').focus({ preventScroll: true });
      } else {
        throw error;
      }
    }
  } catch (error) {
    if (error.status === 401 && !tg?.initData) {
      show('telegram-view');
      return;
    }
    if (error.status === 401) {
      setNotice('Telegram не подтвердил вход', 'Не удалось проверить данные запуска. Закройте Mini App и откройте его заново через бота.');
    } else if (error.status === 503) {
      setNotice('Сервер ещё не настроен', 'Игровой сервер или база данных пока недоступны. Попробуйте позже.');
    } else {
      setNotice('Не удалось подключиться', 'Проверьте соединение и попробуйте ещё раз.');
    }
    show('error-view');
  }
}

$('#company-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const button = $('#create-button');
  const errorText = $('#form-error');
  const name = $('#company-name').value.trim();
  errorText.hidden = true;
  if (name.length < 2 || name.length > 80) {
    errorText.textContent = 'Название должно содержать от 2 до 80 символов.';
    errorText.hidden = false;
    return;
  }

  button.disabled = true;
  button.textContent = 'Создаём компанию…';
  try {
    await api('/api/companies', {
      method: 'POST',
      body: JSON.stringify({ name })
    });
    await loadPlayer();
  } catch (error) {
    errorText.textContent = error.status === 409
      ? 'У вас уже есть компания. Обновляем данные…'
      : error.status === 401
        ? 'Сессия истекла. Закройте Mini App и откройте его снова через бота.'
        : 'Не удалось создать компанию. Попробуйте ещё раз.';
    errorText.hidden = false;
    if (error.status === 409) await loadPlayer();
  } finally {
    button.disabled = false;
    button.innerHTML = 'Основать компанию <span>→</span>';
  }
});

$('#retry-button').addEventListener('click', loadPlayer);
$('#reload-button').addEventListener('click', loadPlayer);

loadPlayer();
