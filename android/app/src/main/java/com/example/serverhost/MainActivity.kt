package com.example.serverhost

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.serverhost.core.logging.ServerLogBus
import com.example.serverhost.files.WebRootFileManager
import com.example.serverhost.files.WebRootEntry
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.serverhost.ai.LocalIncidentAnalyzer
import com.example.serverhost.ai.LocalModelRepository
import com.example.serverhost.telemetry.DeviceTelemetry
import com.example.serverhost.telemetry.DeviceTelemetrySnapshot
import kotlinx.coroutines.delay
import com.example.serverhost.service.HostStatus
import com.example.serverhost.service.ServerHostRuntime
import com.example.serverhost.service.ServerHostService
import com.example.serverhost.service.ServerHostServiceContract
import com.example.serverhost.tunnel.TunnelState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { ServerHostTheme { ServerHostApp() } }
    }
}

@Composable
private fun ServerHostTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(), content = content)
}

private enum class HostTab(val title: String) {
    DASHBOARD("Обзор"), FILES("Файлы"), LOGS("Журнал"), SETTINGS("Настройки")
}

@Composable
private fun ServerHostApp() {
    var selectedTab by remember { mutableStateOf(HostTab.DASHBOARD) }
    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text("ServerHost", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Локальный игровой хост · версия ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        bottomBar = {
            NavigationBar {
                HostTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Text(when(tab) { HostTab.DASHBOARD -> "⌂"; HostTab.FILES -> "▤"; HostTab.LOGS -> "≡"; HostTab.SETTINGS -> "⚙" }) },
                        label = { Text(tab.title) }
                    )
                }
            }
        }
    ) { padding ->
        when (selectedTab) {
            HostTab.DASHBOARD -> DashboardScreen(Modifier.padding(padding))
            HostTab.FILES -> FilesComingSoon(Modifier.padding(padding))
            HostTab.LOGS -> LogsScreen(Modifier.padding(padding))
            HostTab.SETTINGS -> SettingsScreen(Modifier.padding(padding))
        }
    }
}

@Composable
private fun DashboardScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hostStatus by ServerHostRuntime.hostStatus.collectAsState()
    val tunnelState by ServerHostRuntime.tunnelState.collectAsState()
    val aiStatus by ServerHostRuntime.aiStatus.collectAsState()
    val preferences = remember { context.getSharedPreferences(ServerHostServiceContract.PREFERENCE_FILE, Context.MODE_PRIVATE) }
    var port by remember { mutableStateOf(preferences.getInt(ServerHostServiceContract.KEY_PORT, ServerHostServiceContract.DEFAULT_PORT).toString()) }
    val publicUrl = (tunnelState as? TunnelState.Connected)?.publicUrl
    var telemetry by remember { mutableStateOf<DeviceTelemetrySnapshot?>(null) }
    LaunchedEffect(Unit) {
        val collector = DeviceTelemetry(context)
        while (true) {
            telemetry = withContext(Dispatchers.IO) { collector.snapshot() }
            delay(5_000)
        }
    }
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("СОСТОЯНИЕ ХОСТА", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        when(hostStatus) {
                            HostStatus.STOPPED -> "Остановлен"
                            HostStatus.STARTING -> "Запускается…"
                            HostStatus.RUNNING -> "Работает"
                            HostStatus.ERROR -> "Ошибка запуска"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("HTTP · порт ${ServerHostRuntime.localPort}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            OutlinedTextField(
                value = port, onValueChange = { port = it.filter(Char::isDigit).take(5) },
                label = { Text("Порт сервера") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val value = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: return@Button
                        preferences.edit().putInt(ServerHostServiceContract.KEY_PORT, value).apply()
                        ServerHostService.start(context, value)
                    },
                    enabled = hostStatus == HostStatus.STOPPED || hostStatus == HostStatus.ERROR,
                    modifier = Modifier.weight(1f)
                ) { Text("Запустить") }
                OutlinedButton(
                    onClick = { ServerHostService.stop(context) },
                    enabled = hostStatus != HostStatus.STOPPED,
                    modifier = Modifier.weight(1f)
                ) { Text("Остановить") }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CLOUDFLARE TUNNEL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        when(tunnelState) {
                            TunnelState.Stopped -> "Не подключён"
                            TunnelState.Downloading -> "Загрузка cloudflared…"
                            TunnelState.Starting -> "Подключение…"
                            is TunnelState.Connected -> "Публичный адрес активен"
                            is TunnelState.Failed -> "Ошибка подключения"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                    if (publicUrl != null) {
                        Text(publicUrl, color = MaterialTheme.colorScheme.primary)
                        OutlinedButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("ServerHost URL", publicUrl))
                        }) { Text("Скопировать адрес") }
                    }
                    if (tunnelState is TunnelState.Failed) {
                        Text((tunnelState as TunnelState.Failed).reason, color = MaterialTheme.colorScheme.error)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { ServerHostService.startTunnel(context) }, enabled = hostStatus == HostStatus.RUNNING && tunnelState == TunnelState.Stopped) { Text("Открыть доступ") }
                        OutlinedButton(onClick = { ServerHostService.stopTunnel(context) }, enabled = tunnelState !is TunnelState.Stopped) { Text("Отключить") }
                    }
                }
            }
        }
        item {
            Text("Папка сайта: files/www", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Проверка сервера: http://127.0.0.1:${ServerHostRuntime.localPort}/health", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AI SUPERVISOR", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(aiStatus, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Локальная проверка RAM, памяти приложения, хранилища и нагрузки CPU каждые 15 секунд. Анализ работает без интернета.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("УСТРОЙСТВО", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val snapshot = telemetry
                    if (snapshot == null) {
                        Text("Сбор показателей…")
                    } else {
                        Text(snapshot.deviceModel, fontWeight = FontWeight.SemiBold)
                        Text("Android ${snapshot.androidVersion} · API ${snapshot.sdkInt}")
                        Text("Память приложения: ${snapshot.appMemoryUsedMb} / ${snapshot.appMemoryMaximumMb} МБ")
                        Text("Свободная RAM: ${snapshot.systemMemoryAvailableMb} / ${snapshot.systemMemoryTotalMb} МБ")
                        Text("Хранилище: ${snapshot.internalStorageFreeMb} / ${snapshot.internalStorageTotalMb} МБ свободно / всего")
                        Text(if (snapshot.systemMemoryLow) "Система сообщает о низкой памяти" else "Системная память в норме",
                            color = if (snapshot.systemMemoryLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilesComingSoon(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val manager = remember(context) {
        WebRootFileManager(java.io.File(context.filesDir, "www"), ServerLogBus())
    }
    var currentPath by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<WebRootEntry>>(emptyList()) }
    var folderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            busy = true
            runCatching { withContext(Dispatchers.IO) { manager.list(currentPath) } }
                .onSuccess { entries = it; message = "" }
                .onFailure { message = it.message ?: "Не удалось прочитать папку" }
            busy = false
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            var imported = 0
            val failures = mutableListOf<String>()
            uris.forEach { uri ->
                runCatching {
                    withContext(Dispatchers.IO) {
                        val displayName = context.contentResolver.query(
                            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                            ?: "upload-${System.currentTimeMillis()}"
                        val tempDir = java.io.File(context.cacheDir, "serverhost-upload-${System.nanoTime()}")
                        check(tempDir.mkdirs()) { "Не удалось создать временную папку" }
                        val tempFile = java.io.File(tempDir, displayName)
                        try {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                tempFile.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("Не удалось открыть файл")
                            manager.importFile(tempFile, currentPath)
                        } finally {
                            tempDir.deleteRecursively()
                        }
                    }
                }.onSuccess { imported++ }
                    .onFailure { failures += it.message ?: "Ошибка загрузки" }
            }
            message = if (failures.isEmpty()) "Загружено файлов: $imported"
                else "Загружено: $imported. Ошибки: ${failures.take(2).joinToString("; ")}"
            refresh()
            busy = false
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching {
                withContext(Dispatchers.IO) {
                    val temp = java.io.File(context.cacheDir, "serverhost-import-${System.currentTimeMillis()}.zip")
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            temp.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("Не удалось открыть выбранный файл")
                        manager.importZip(temp, currentPath)
                    } finally {
                        temp.delete()
                    }
                }
            }.onSuccess { result ->
                message = "Импортировано: ${result.importedFiles} файлов, ${result.importedDirectories} папок"
                refresh()
            }.onFailure { message = it.message ?: "Ошибка импорта ZIP" }
            busy = false
        }
    }

    LaunchedEffect(currentPath) { refresh() }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Файлы сайта", style = MaterialTheme.typography.headlineSmall)
        Text(if (currentPath.isBlank()) "/files/www" else "/files/www/$currentPath",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { currentPath = currentPath.substringBeforeLast('/', "") },
                    enabled = currentPath.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) { Text("Назад", maxLines = 1) }
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                ) { Text("Файлы", maxLines = 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Импорт ZIP", maxLines = 1) }
                OutlinedButton(
                    onClick = { refresh() },
                    modifier = Modifier.weight(1f)
                ) { Text("Обновить", maxLines = 1) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = { Text("Новая папка") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Button(onClick = {
                val name = folderName.trim()
                if (name.isNotEmpty() && '/' !in name && '\\' !in name) {
                    val target = listOf(currentPath, name).filter { it.isNotBlank() }.joinToString("/")
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { manager.createDirectory(target) } }
                            .onSuccess { folderName = ""; refresh() }
                            .onFailure { message = it.message ?: "Ошибка создания папки" }
                    }
                }
            }) { Text("Создать") }
        }
        if (renameTarget != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("Новое имя") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Button(onClick = {
                    val target = renameTarget ?: return@Button
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { manager.rename(target, renameValue.trim()) } }
                            .onSuccess { renameTarget = null; renameValue = ""; refresh() }
                            .onFailure { message = it.message ?: "Ошибка переименования" }
                    }
                }) { Text("Сохранить") }
                OutlinedButton(onClick = { renameTarget = null }) { Text("Отмена") }
            }
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        if (busy) Text("Выполняется операция…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (entries.isEmpty() && !busy) item {
                Text("Папка пуста", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(entries, key = { it.relativePath }) { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(
                            Modifier.weight(1f).clickable(enabled = entry.isDirectory) {
                                currentPath = entry.relativePath
                            }
                        ) {
                            Text(
                                (if (entry.isDirectory) "📁 " else "📄 ") + entry.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (entry.isDirectory) "Папка" else "${entry.sizeBytes} байт",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = {
                            renameTarget = entry.relativePath
                            renameValue = entry.name
                        }) { Text("Имя") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        manager.delete(entry.relativePath, recursive = true)
                                    }
                                }.onSuccess { refresh() }
                                    .onFailure { message = it.message ?: "Ошибка удаления" }
                            }
                        }) { Text("Удалить") }
                    }
                }
            }
        }
    }
}
@Composable
private fun LogsScreen(modifier: Modifier = Modifier) {
    val logs by ServerHostRuntime.logs.collectAsState()
    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Журнал событий", style = MaterialTheme.typography.headlineSmall) }
        if (logs.isEmpty()) item { Text("Записей пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(logs.reversed()) { entry ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("${entry.level} · ${entry.source}", style = MaterialTheme.typography.labelMedium, color = when(entry.level.name) { "ERROR" -> MaterialTheme.colorScheme.error; "WARN" -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.primary })
                Text(entry.message, style = MaterialTheme.typography.bodyMedium)
                Text(entry.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Divider()
            }
        }
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences(ServerHostServiceContract.PREFERENCE_FILE, Context.MODE_PRIVATE) }
    val aiPreferences = remember { context.getSharedPreferences("serverhost_ai_settings", Context.MODE_PRIVATE) }
    val credentialVault = remember(context) { com.example.serverhost.ai.AiCredentialVault(context) }
    val settingsScope = rememberCoroutineScope()
    var localModelInstalled by remember { mutableStateOf(LocalModelRepository.isInstalled(context)) }
    var localModelBusy by remember { mutableStateOf(false) }
    var localModelProgress by remember { mutableStateOf(0f) }
    var token by remember { mutableStateOf(preferences.getString(ServerHostServiceContract.KEY_TELEGRAM_BOT_TOKEN, "") ?: "") }
    var secret by remember { mutableStateOf(preferences.getString(ServerHostServiceContract.KEY_TELEGRAM_WEBHOOK_SECRET, "") ?: "") }
    var autoTunnel by remember { mutableStateOf(preferences.getBoolean(ServerHostServiceContract.KEY_AUTO_START_TUNNEL, false)) }
    var cloudEnabled by remember { mutableStateOf(aiPreferences.getBoolean("cloud_analysis_enabled", false)) }
    var cloudEndpoint by remember { mutableStateOf(aiPreferences.getString("cloud_endpoint", "") ?: "") }
    var cloudModel by remember { mutableStateOf(aiPreferences.getString("cloud_model", "") ?: "") }
    var cloudKey by remember { mutableStateOf("") }
    var aiMessage by remember { mutableStateOf("") }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = token, onValueChange = { token = it },
            label = { Text("Telegram Bot Token") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = secret, onValueChange = { secret = it },
            label = { Text("Webhook secret (если используется)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Автозапуск Cloudflare")
                Text("Поднимать публичный туннель вместе с сервером", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = autoTunnel, onCheckedChange = { autoTunnel = it })
        }

        Divider()
        Text("ЛОКАЛЬНЫЙ ИИ · ОСНОВНОЙ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Qwen3 0.6B Q4_K_M работает прямо на телефоне через llama.cpp. Модель скачивается отдельно (около 484 МБ), не включается в APK и не отправляет диагностику в сеть. После каждого анализа модель выгружается из памяти.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            if (localModelInstalled) "Модель установлена · ${LocalModelRepository.modelFile(context).length() / (1024 * 1024)} МБ"
            else "Модель не установлена",
            style = MaterialTheme.typography.bodyMedium,
            color = if (localModelInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (localModelBusy && !localModelInstalled) Text("Загрузка модели: ${(localModelProgress * 100).toInt()}%")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !localModelBusy && !localModelInstalled,
                modifier = Modifier.weight(1f),
                onClick = {
                    settingsScope.launch {
                        localModelBusy = true
                        localModelProgress = 0f
                        aiMessage = "Загружаю локальную модель…"
                        try {
                            LocalModelRepository.download(context) { downloaded, total ->
                                withContext(Dispatchers.Main) {
                                    localModelProgress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                }
                            }
                            localModelInstalled = true
                            aiMessage = "Локальная модель установлена. Можно проверить её работу."
                        } catch (error: Exception) {
                            aiMessage = "Не удалось скачать модель: ${error.message}"
                        } finally {
                            localModelBusy = false
                        }
                    }
                }
            ) { Text(if (localModelBusy) "Загрузка…" else "Скачать модель · ~484 МБ") }
            OutlinedButton(
                enabled = localModelInstalled && !localModelBusy,
                onClick = {
                    settingsScope.launch {
                        localModelBusy = true
                        try {
                            LocalModelRepository.delete(context)
                            localModelInstalled = false
                            aiMessage = "Локальная модель удалена."
                        } catch (error: Exception) {
                            aiMessage = "Ошибка удаления: ${error.message}"
                        } finally {
                            localModelBusy = false
                        }
                    }
                }
            ) { Text("Удалить") }
        }
        OutlinedButton(
            enabled = localModelInstalled && !localModelBusy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                settingsScope.launch {
                    localModelBusy = true
                    aiMessage = "Проверяю локальную модель…"
                    try {
                        val answer = LocalIncidentAnalyzer.selfTest(context)
                        aiMessage = "Локальный ИИ ответил: ${answer.take(500)}"
                    } catch (error: Exception) {
                        aiMessage = "Тест локального ИИ не пройден: ${error.message}"
                    } finally {
                        localModelBusy = false
                    }
                }
            }
        ) { Text("Проверить локальный ИИ") }

        Divider()
        Text("ОБЛАЧНЫЙ ИИ · РЕЗЕРВНЫЙ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Локальные правила и установленная языковая модель работают без облака. Облачный анализ — только резерв при отсутствии или ошибке локальной модели. Ключ хранится в Android Keystore.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Облачный анализ инцидентов")
                Text("Отправлять только обезличенные показатели и код проблемы", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = cloudEnabled, onCheckedChange = { cloudEnabled = it })
        }
        OutlinedTextField(
            value = cloudEndpoint, onValueChange = { cloudEndpoint = it },
            label = { Text("HTTPS endpoint /chat/completions") },
            placeholder = { Text("https://provider.example/v1/chat/completions") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cloudModel, onValueChange = { cloudModel = it },
            label = { Text("Название модели") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cloudKey, onValueChange = { cloudKey = it },
            label = { Text(if (credentialVault.hasCredential()) "Новый API-ключ (оставь пустым, чтобы сохранить текущий)" else "API-ключ провайдера") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            if (credentialVault.hasCredential()) "API-ключ зашифрован и сохранён на устройстве."
            else "API-ключ ещё не задан.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (aiMessage.isNotBlank()) {
            Text(aiMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    credentialVault.clear()
                    cloudKey = ""
                    cloudEnabled = false
                    aiPreferences.edit().putBoolean("cloud_analysis_enabled", false).apply()
                    aiMessage = "Ключ удалён с устройства; облачный анализ выключен."
                },
                modifier = Modifier.weight(1f)
            ) { Text("Удалить ключ") }
            Button(
                onClick = {
                    val endpoint = cloudEndpoint.trim()
                    val model = cloudModel.trim()
                    val key = cloudKey.trim()
                    if (cloudEnabled && (!endpoint.startsWith("https://") || model.isBlank() || (!credentialVault.hasCredential() && key.isBlank()))) {
                        aiMessage = "Для включения укажи HTTPS endpoint, модель и API-ключ."
                    } else {
                        runCatching {
                            if (key.isNotBlank()) credentialVault.save(key)
                            aiPreferences.edit()
                                .putString("cloud_endpoint", endpoint)
                                .putString("cloud_model", model)
                                .putBoolean("cloud_analysis_enabled", cloudEnabled)
                                .apply()
                            preferences.edit()
                                .putString(ServerHostServiceContract.KEY_TELEGRAM_BOT_TOKEN, token.trim())
                                .putString(ServerHostServiceContract.KEY_TELEGRAM_WEBHOOK_SECRET, secret.trim())
                                .putBoolean(ServerHostServiceContract.KEY_AUTO_START_TUNNEL, autoTunnel)
                                .apply()
                        }.onSuccess {
                            cloudKey = ""
                            aiMessage = "Настройки сохранены."
                        }.onFailure {
                            aiMessage = "Не удалось сохранить: ${it.message}"
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Сохранить") }
        }
        Text("Облачная модель не получает токены Telegram, ключи, файлы игры, содержимое запросов или необработанные журналы. Автоматическое выполнение команд отключено.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
