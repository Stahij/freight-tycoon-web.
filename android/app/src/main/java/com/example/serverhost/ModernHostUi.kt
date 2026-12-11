package com.example.serverhost

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Process
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.serverhost.ai.LocalIncidentAnalyzer
import com.example.serverhost.ai.LocalModelRepository
import com.example.serverhost.service.HostStatus
import com.example.serverhost.service.ServerHostRuntime
import com.example.serverhost.service.ServerHostService
import com.example.serverhost.service.ServerHostServiceContract
import com.example.serverhost.telemetry.DeviceTelemetry
import com.example.serverhost.telemetry.DeviceTelemetrySnapshot
import com.example.serverhost.tunnel.TunnelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat

private val Ink = Color(0xFF080D16)
private val Panel = Color(0xFF111B2A)
private val PanelRaised = Color(0xFF172438)
private val Line = Color(0xFF26364B)
private val Mint = Color(0xFF53E0C1)
private val Blue = Color(0xFF63A9FF)
private val Amber = Color(0xFFFFC46B)
private val Red = Color(0xFFFF7185)
private val Muted = Color(0xFF91A3B9)
private val MainText = Color(0xFFEAF2FC)

private data class LiveSample(
    val at: Long,
    val cpu: Float,
    val ram: Float,
    val storage: Float,
    val rxBytes: Long,
    val txBytes: Long
)

@Composable
fun ServerHostDashboardScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val host by ServerHostRuntime.hostStatus.collectAsState()
    val tunnel by ServerHostRuntime.tunnelState.collectAsState()
    val aiStatus by ServerHostRuntime.aiStatus.collectAsState()
    val logs by ServerHostRuntime.logs.collectAsState()
    val prefs = remember { context.getSharedPreferences(ServerHostServiceContract.PREFERENCE_FILE, Context.MODE_PRIVATE) }
    var port by remember { mutableStateOf(prefs.getInt(ServerHostServiceContract.KEY_PORT, ServerHostServiceContract.DEFAULT_PORT).toString()) }
    var snapshot by remember { mutableStateOf<DeviceTelemetrySnapshot?>(null) }
    var samples by remember { mutableStateOf<List<LiveSample>>(emptyList()) }
    var batteryC by remember { mutableStateOf<Int?>(null) }
    var networkRate by remember { mutableStateOf("—") }
    var previousRx by remember { mutableLongStateOf(-1L) }
    var previousTx by remember { mutableLongStateOf(-1L) }
    var previousCpu by remember { mutableLongStateOf(-1L) }
    var previousUptime by remember { mutableLongStateOf(-1L) }
    val publicUrl = (tunnel as? TunnelState.Connected)?.publicUrl

    LaunchedEffect(Unit) {
        val telemetry = DeviceTelemetry(context)
        while (true) {
            val next = withContext(Dispatchers.IO) { telemetry.snapshot() }
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val cpuDelta = if (previousCpu >= 0L && previousUptime >= 0L) (next.processCpuTimeMs - previousCpu).coerceAtLeast(0L) else 0L
            val timeDelta = if (previousUptime >= 0L) (next.deviceUptimeMs - previousUptime).coerceAtLeast(1L) else 1L
            val cpu = ((cpuDelta.toDouble() / timeDelta.toDouble()) * 100.0).coerceIn(0.0, 100.0).toFloat()
            val ram = if (next.systemMemoryTotalMb > 0) (1f - next.systemMemoryAvailableMb.toFloat() / next.systemMemoryTotalMb).coerceIn(0f, 1f) else 0f
            val storage = if (next.internalStorageTotalMb > 0) (1f - next.internalStorageFreeMb.toFloat() / next.internalStorageTotalMb).coerceIn(0f, 1f) else 0f
            val rxRate = if (previousRx >= 0L && rx >= previousRx) (rx - previousRx) / 5L else 0L
            val txRate = if (previousTx >= 0L && tx >= previousTx) (tx - previousTx) / 5L else 0L
            networkRate = if (rx < 0L || tx < 0L) "недоступно" else "↓ ${formatRate(rxRate)}  ↑ ${formatRate(txRate)}"
            previousRx = rx
            previousTx = tx
            previousCpu = next.processCpuTimeMs
            previousUptime = next.deviceUptimeMs
            snapshot = next
            samples = (samples + LiveSample(next.capturedAtEpochMs, cpu, ram, storage, rx, tx)).takeLast(36)
            val battery = context.registerReceiver(null, IntentFilterCompat.batteryChanged())
            batteryC = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.div(10)
            delay(5_000L)
        }
    }

    val running = host == HostStatus.RUNNING
    LazyColumn(
        modifier.fillMaxSize().background(Ink),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("SERVERHOST", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
                    Text("Control center", color = MainText, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("Локальная инфраструктура · Android", color = Muted, fontSize = 12.sp)
                }
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1A786F), Color(0xFF245B91)))),
                    contentAlignment = Alignment.Center
                ) { Text("SH", color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp) }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF123B42), Color(0xFF172D48), Color(0xFF17243A))))
                    .border(1.dp, Color(0xFF2A5B63), RoundedCornerShape(24.dp)).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(if (running) Mint.copy(alpha=.16f) else Amber.copy(alpha=.14f)), contentAlignment = Alignment.Center) {
                    Text(if (running) "●" else "Ⅱ", color = if (running) Mint else Amber, fontSize = 22.sp)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (running) "ХОСТ АКТИВЕН" else if (host == HostStatus.STARTING) "ЗАПУСК" else if (host == HostStatus.ERROR) "ОШИБКА ХОСТА" else "ХОСТ ОСТАНОВЛЕН",
                        color = if (running) Mint else Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text(if (running) "Сервер принимает подключения" else "Состояние: ${hostLabel(host)}", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("HTTP · порт ${ServerHostRuntime.localPort}", color = Muted, fontSize = 12.sp)
                }
                Text(if (running) "ONLINE" else "OFFLINE", color = if (running) Mint else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val value = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: return@Button
                        prefs.edit().putInt(ServerHostServiceContract.KEY_PORT, value).apply()
                        ServerHostService.start(context, value)
                    },
                    enabled = host == HostStatus.STOPPED || host == HostStatus.ERROR,
                    modifier = Modifier.weight(1f).height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink),
                    shape = RoundedCornerShape(15.dp)
                ) { Text("▶  Запустить", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = { ServerHostService.stop(context) },
                    enabled = host != HostStatus.STOPPED,
                    modifier = Modifier.weight(1f).height(50.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MainText)
                ) { Text("■  Остановить", fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = port, onValueChange = { port = it.filter(Char::isDigit).take(5) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Порт HTTP") },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Mint, unfocusedBorderColor = Line, focusedTextColor = MainText, unfocusedTextColor = MainText, focusedLabelColor = Mint, unfocusedLabelColor = Muted)
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile("CPU процесса", samples.lastOrNull()?.cpu?.let { "${it.toInt()}%" } ?: "—", "живой замер", Blue, Modifier.weight(1f))
                MetricTile("RAM системы", snapshot?.let { "${(100f - it.systemMemoryAvailableMb * 100f / it.systemMemoryTotalMb.coerceAtLeast(1)).toInt()}%" } ?: "—", snapshot?.let { "${it.systemMemoryAvailableMb} МБ свободно" } ?: "сбор данных", Mint, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile("Хранилище", samples.lastOrNull()?.storage?.let { "${(it*100).toInt()}%" } ?: "—", snapshot?.let { "${it.internalStorageFreeMb} МБ свободно" } ?: "сбор данных", Amber, Modifier.weight(1f))
                MetricTile("Сеть устройства", networkRate, "входящий / исходящий", Blue, Modifier.weight(1f), compact = true)
            }
        }
        item {
            SectionHeading("МОНИТОРИНГ", "Обновление каждые 5 секунд")
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    MiniChart("CPU · процесс ServerHost", samples.map { it.cpu }, Blue, "${samples.lastOrNull()?.cpu?.toInt() ?: 0}%")
                    MiniChart("Использование RAM", samples.map { it.ram * 100f }, Mint, "${samples.lastOrNull()?.ram?.times(100)?.toInt() ?: 0}%")
                    MiniChart("Занято хранилище приложения", samples.map { it.storage * 100f }, Amber, "${samples.lastOrNull()?.storage?.times(100)?.toInt() ?: 0}%")
                    Text("CPU — время процесса приложения; сеть — суммарный трафик устройства. Это не метрики только HTTP-сервера.", color = Muted, fontSize = 10.sp)
                }
            }
        }
        item {
            SectionHeading("ПУБЛИЧНЫЙ ДОСТУП", "Cloudflare Quick Tunnel")
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(if (tunnel is TunnelState.Connected) Mint else Muted))
                        Spacer(Modifier.width(8.dp))
                        Text(tunnelLabel(tunnel), color = MainText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(if (tunnel is TunnelState.Connected) "SECURE" else "TUNNEL", color = if (tunnel is TunnelState.Connected) Mint else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    if (publicUrl != null) {
                        Text(publicUrl, color = Mint, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        OutlinedButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ServerHost URL", publicUrl))
                        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) { Text("Копировать публичный адрес") }
                    }
                    if (tunnel is TunnelState.Failed) Text((tunnel as TunnelState.Failed).reason, color = Red, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { ServerHostService.startTunnel(context) }, enabled = running && tunnel == TunnelState.Stopped, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Ink), shape = RoundedCornerShape(13.dp)) { Text("Подключить") }
                        OutlinedButton(onClick = { ServerHostService.stopTunnel(context) }, enabled = tunnel !is TunnelState.Stopped, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) { Text("Отключить") }
                    }
                }
            }
        }
        item {
            SectionHeading("AI DISPATCHER", "Локальный анализ состояния")
            SurfaceCard {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF203B59)), contentAlignment = Alignment.Center) {
                        Text("✦", color = Blue, fontSize = 23.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("ServerHost Intelligence", color = MainText, fontWeight = FontWeight.Bold)
                        Text(aiStatus, color = if (aiStatus.contains("норме") || aiStatus.contains("завершён")) Mint else Amber, fontSize = 12.sp)
                        Text(if (LocalModelRepository.isInstalled(context)) "Qwen3 0.6B · локальная модель установлена" else "Локальная модель ещё не загружена · доступен мониторинг по правилам", color = Muted, fontSize = 11.sp)
                    }
                }
                val incidents = logs.filter { it.source in setOf("ai-supervisor", "local-ai", "ai-analysis") }.takeLast(3).reversed()
                if (incidents.isNotEmpty()) {
                    HorizontalDivider(color = Line)
                    incidents.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${entry.level} · ${entry.source}", color = if (entry.level.name == "ERROR") Red else Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(entry.message, color = MainText, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else Text("Инцидентов пока нет. Локальный мониторинг работает независимо от языковой модели.", color = Muted, fontSize = 11.sp)
            }
        }
        item {
            SectionHeading("УСТРОЙСТВО", snapshot?.deviceModel ?: "Считывание телеметрии")
            SurfaceCard {
                val s = snapshot
                if (s == null) Text("Получаем показатели…", color = Muted)
                else {
                    InfoLine("Android", "${s.androidVersion} · API ${s.sdkInt}")
                    InfoLine("Память приложения", "${s.appMemoryUsedMb} / ${s.appMemoryMaximumMb} МБ")
                    InfoLine("RAM свободно", "${s.systemMemoryAvailableMb} / ${s.systemMemoryTotalMb} МБ")
                    InfoLine("Хранилище свободно", "${s.internalStorageFreeMb} / ${s.internalStorageTotalMb} МБ")
                    InfoLine("Температура батареи", batteryC?.let { "$it °C" } ?: "недоступно")
                    InfoLine("Uptime устройства", formatUptime(s.deviceUptimeMs))
                    Text(if (s.systemMemoryLow) "Система сообщает о дефиците памяти" else "Критических сигналов Android по памяти нет", color = if (s.systemMemoryLow) Red else Mint, fontSize = 11.sp)
                }
            }
        }
        item {
            Text("Папка Web Root: /files/www", color = Muted, fontSize = 11.sp)
            Text("Локальная проверка: http://127.0.0.1:${ServerHostRuntime.localPort}/health", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
fun ServerHostChatScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { mutableStateOf(LocalModelRepository.isInstalled(context)) }
    val host by ServerHostRuntime.hostStatus.collectAsState()
    val tunnel by ServerHostRuntime.tunnelState.collectAsState()
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("Я локальный помощник ServerHost. Могу объяснить показатели хоста и помочь разобраться с ошибками. Модель работает на устройстве и не выполняет команды.") }
    var error by remember { mutableStateOf("") }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    Column(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1422), Ink, Color(0xFF070B13)))).padding(horizontal = 18.dp, vertical = 16.dp)) {
        Text("SERVERHOST INTELLIGENCE", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.1.sp)
        Text("AI Control", color = MainText, fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text("Локальный интеллект · приватная обработка", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF142C43), Color(0xFF102B31), Color(0xFF172438))))
                .border(1.dp, Color(0xFF2B5360), RoundedCornerShape(24.dp)).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFF244B68)), contentAlignment = Alignment.Center) { Text("✦", color = Blue, fontSize = 24.sp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Qwen3 0.6B", color = MainText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(if (installed.value) "ON-DEVICE · ГОТОВА" else "МОДЕЛЬ НЕ УСТАНОВЛЕНА", color = if (installed.value) Mint else Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (installed.value) Mint else Amber))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("ХОСТ", hostLabel(host), if (host == HostStatus.RUNNING) Mint else Amber)
                StatusPill("ТУННЕЛЬ", tunnelLabel(tunnel), if (tunnel is TunnelState.Connected) Mint else Muted)
            }
            if (!installed.value) {
                if (busy) LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth(), color = Mint)
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            error = "Загрузка модели…"
                            try {
                                LocalModelRepository.download(context) { done, total ->
                                    withContext(Dispatchers.Main) { downloadProgress = done.toFloat() / total.coerceAtLeast(1L).toFloat() }
                                }
                                installed.value = true
                                error = "Модель готова к работе."
                            } catch (e: Exception) { error = "Ошибка загрузки: ${e.message}" }
                            finally { busy = false }
                        }
                    },
                    enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink),
                    shape = RoundedCornerShape(13.dp)
                ) { Text(if (busy) "Загрузка…" else "Скачать локальную модель · 484 МБ") }
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier.weight(1f, fill = true).fillMaxWidth().clip(RoundedCornerShape(23.dp))
                .background(Panel).border(1.dp, Line, RoundedCornerShape(23.dp)).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ДИАЛОГ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
                Text("LOCAL SESSION", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PanelRaised).padding(15.dp)) {
                LazyColumn(Modifier.fillMaxSize()) {
                    item { Text(answer, color = MainText, fontSize = 14.sp, lineHeight = 21.sp) }
                    if (error.isNotBlank()) item { Text(error, color = if (error.startsWith("Ошибка")) Red else Mint, fontSize = 11.sp) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = input, onValueChange = { input = it.take(1200) },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(PanelRaised).padding(15.dp),
            textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 14.sp),
            decorationBox = { inner ->
                Box {
                    if (input.isBlank()) Text("Спроси о работе хоста…", color = Muted, fontSize = 14.sp)
                    inner()
                }
            }
        )
        Spacer(Modifier.height(9.dp))
        Button(
            onClick = {
                val prompt = input.trim()
                if (prompt.isNotEmpty() && !busy) {
                    busy = true
                    input = ""
                    error = "Локальная модель формирует ответ…"
                    scope.launch {
                        try {
                            val telemetry = withContext(Dispatchers.IO) { DeviceTelemetry(context).snapshot() }
                            answer = LocalIncidentAnalyzer.chat(
                                context, prompt, telemetry, hostLabel(host), tunnelLabel(tunnel)
                            )
                            error = ""
                        } catch (e: Exception) { error = "Ошибка локального ИИ: ${e.message}" }
                        finally { busy = false }
                    }
                }
            },
            enabled = installed.value && !busy && input.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink),
            shape = RoundedCornerShape(14.dp)
        ) { Text(if (busy) "Обработка…" else "Отправить запрос  →", fontWeight = FontWeight.Bold) }
        Text("Данные устройства передаются только локальной модели. Управлять сервером или выполнять команды ассистент не может.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun StatusPill(label: String, value: String, tint: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x33000000)).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
        Text("$label · $value", color = MainText, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MetricTile(title: String, value: String, hint: String, accent: Color, modifier: Modifier = Modifier, compact: Boolean = false) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Panel).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = accent, fontSize = if (compact) 15.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(hint, color = Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(title, color = MainText, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        Text(subtitle, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).border(1.dp, Line, RoundedCornerShape(20.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
}

@Composable
private fun MiniChart(title: String, values: List<Float>, color: Color, valueLabel: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(valueLabel, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(42.dp)) {
            val points = values.takeLast(36)
            if (points.size >= 2) {
                val max = (points.maxOrNull() ?: 100f).coerceAtLeast(10f)
                val min = (points.minOrNull() ?: 0f).coerceAtMost(0f)
                val span = (max - min).coerceAtLeast(1f)
                val path = Path()
                points.forEachIndexed { index, v ->
                    val x = size.width * index / (points.size - 1).toFloat()
                    val y = size.height - ((v - min) / span) * (size.height - 5.dp.toPx()) - 2.dp.toPx()
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawLine(color.copy(alpha=.12f), Offset(0f, size.height-1), Offset(size.width, size.height-1), strokeWidth=1.dp.toPx())
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width=2.5.dp.toPx(), cap=StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 11.sp)
        Text(value, color = MainText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

private fun hostLabel(status: HostStatus) = when (status) {
    HostStatus.STOPPED -> "остановлен"
    HostStatus.STARTING -> "запускается"
    HostStatus.RUNNING -> "работает"
    HostStatus.ERROR -> "ошибка"
}
private fun tunnelLabel(state: TunnelState) = when (state) {
    TunnelState.Stopped -> "Не подключён"
    TunnelState.Downloading -> "Загрузка компонента…"
    TunnelState.Starting -> "Устанавливаем соединение…"
    is TunnelState.Connected -> "Публичный HTTPS активен"
    is TunnelState.Failed -> "Ошибка туннеля"
}
private fun formatRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1024L * 1024L -> "${DecimalFormat("0.0").format(bytesPerSecond / 1024.0 / 1024.0)} MB/s"
    bytesPerSecond >= 1024L -> "${DecimalFormat("0").format(bytesPerSecond / 1024.0)} KB/s"
    else -> "$bytesPerSecond B/s"
}
private fun formatUptime(ms: Long): String {
    val seconds = ms / 1000L
    return "${seconds / 86400}д ${(seconds % 86400) / 3600}ч ${(seconds % 3600) / 60}м"
}
private object IntentFilterCompat {
    fun batteryChanged(): android.content.IntentFilter = android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)
}
