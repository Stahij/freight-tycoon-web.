package com.example.serverhost.service

object ServerHostServiceContract {
    const val PREFERENCE_FILE = "serverhost_config"
    const val KEY_PORT = "server_port"
    const val KEY_TELEGRAM_BOT_TOKEN = "telegram_bot_token"
    const val KEY_TELEGRAM_WEBHOOK_SECRET = "telegram_webhook_secret"
    const val KEY_AUTO_START_TUNNEL = "auto_start_tunnel"
    const val DEFAULT_PORT = 8080
}
