package com.example.serverhost.telemetry

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Process
import com.serverhost.core.logging.ServerLogBus
import java.util.concurrent.TimeUnit

data class DeviceTelemetrySnapshot(
    val capturedAtEpochMs: Long,
    val deviceModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val appMemoryUsedMb: Long,
    val appMemoryMaximumMb: Long,
    val systemMemoryAvailableMb: Long,
    val systemMemoryTotalMb: Long,
    val systemMemoryLow: Boolean,
    val processCpuTimeMs: Long,
    val processUptimeMs: Long,
    val internalStorageFreeMb: Long,
    val internalStorageTotalMb: Long
)

/**
 * Lightweight, read-only telemetry for the local dashboard.
 * Does not collect identifiers, location, installed-app inventory, or network payloads.
 */
class DeviceTelemetry(
    context: Context,
    private val logs: ServerLogBus
) {
    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val dataDirectory = appContext.filesDir

    fun snapshot(): DeviceTelemetrySnapshot {
        val memory = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memory)

        val runtime = Runtime.getRuntime()
        val debugMemory = Debug.MemoryInfo()
        Debug.getMemoryInfo(debugMemory)

        val snapshot = DeviceTelemetrySnapshot(
            capturedAtEpochMs = System.currentTimeMillis(),
            deviceModel = listOf(Build.MANUFACTURER, Build.MODEL)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .take(80),
            androidVersion = Build.VERSION.RELEASE.orEmpty().take(32),
            sdkInt = Build.VERSION.SDK_INT,
            appMemoryUsedMb = debugMemory.totalPss.toLong() / 1024L,
            appMemoryMaximumMb = runtime.maxMemory() / (1024L * 1024L),
            systemMemoryAvailableMb = memory.availMem / (1024L * 1024L),
            systemMemoryTotalMb = memory.totalMem / (1024L * 1024L),
            systemMemoryLow = memory.lowMemory,
            processCpuTimeMs = Process.getElapsedCpuTime(),
            processUptimeMs = TimeUnit.MILLISECONDS.convert(
                android.os.SystemClock.elapsedRealtime(),
                TimeUnit.MILLISECONDS
            ),
            internalStorageFreeMb = dataDirectory.usableSpace / (1024L * 1024L),
            internalStorageTotalMb = dataDirectory.totalSpace / (1024L * 1024L)
        )

        logs.info(
            "telemetry",
            "Snapshot captured: app=${snapshot.appMemoryUsedMb}MB, " +
                "freeStorage=${snapshot.internalStorageFreeMb}MB, " +
                "systemAvailable=${snapshot.systemMemoryAvailableMb}MB"
        )
        return snapshot
    }
}
