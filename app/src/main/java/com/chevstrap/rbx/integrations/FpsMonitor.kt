package com.chevstrap.rbx.integrations

import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import com.chevstrap.rbx.App
import com.chevstrap.rbx.appDirectories.CommonAppData
import com.chevstrap.rbx.ui.FpsOverlay
import com.chevstrap.rbx.utility.PerformanceHudRules
import com.chevstrap.rbx.utility.RootShell
import java.util.Locale

object FpsMonitor {

    private const val TAG = "FpsMonitor"
    private const val INTERVAL_MS = 1_000L
    private const val MAX_SAMPLES = 61
    private const val MAX_LAYERS = 12
    private const val LAST_FPS_TTL_MS = 5_000L
    private const val SESSION_LOSS_GRACE_MS = 12_000L
    private const val NANOS_PER_SECOND = 1_000_000_000.0

    private val lock = Any()

    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var sampleRunnable: Runnable? = null
    private var generation = 0L
    private var running = false
    private var lastFps: String? = null
    private var lastFpsAt = 0L
    private var cachedLayer: String? = null
    private var cachedLayerPackage: String? = null
    private var sampleCount = 0L
    private var disabledSampleCount = 0L
    private var sampleCpuNanos = 0L
    private var measurementStartedAt = 0L
    private var measurementStoppedAt = 0L
    private var noGameSince = 0L

    private fun sampleRunnableFor(runGeneration: Long): Runnable = object : Runnable {
        override fun run() {
            if (!isCurrentRun(runGeneration)) return

            val startedCpu = android.os.Debug.threadCpuTimeNanos()
            var overlayEnabled = false
            try {
                overlayEnabled = App.config.data.fpsOverlayEnabled
                sample(runGeneration)
            } catch (e: Exception) {
                App.logger.writeException(TAG, e)
            } finally {
                val cpu = (android.os.Debug.threadCpuTimeNanos() - startedCpu).coerceAtLeast(0L)
                synchronized(lock) {
                    if (running && generation == runGeneration) {
                        sampleCount++
                        if (!overlayEnabled) disabledSampleCount++
                        sampleCpuNanos += cpu
                    }
                }
            }

            synchronized(lock) {
                if (running && generation == runGeneration) handler?.postDelayed(this, INTERVAL_MS)
            }
        }
    }

    @JvmStatic
    fun start() {
        synchronized(lock) {
            if (running || !App.config.data.fpsOverlayEnabled) {
                return
            }

            running = true
            val runGeneration = ++generation
            sampleCount = 0L
            disabledSampleCount = 0L
            sampleCpuNanos = 0L
            measurementStartedAt = System.currentTimeMillis()
            measurementStoppedAt = 0L
            noGameSince = 0L

            val thread = HandlerThread("chevstrap-fps-monitor")
            thread.start()

            val createdHandler = Handler(thread.looper)
            handlerThread = thread
            handler = createdHandler

            val task = sampleRunnableFor(runGeneration)
            sampleRunnable = task
            createdHandler.post(task)
        }
    }

    @JvmStatic
    fun stop() {
        synchronized(lock) {
            running = false
            generation++
            measurementStoppedAt = System.currentTimeMillis()
            sampleRunnable?.let { handler?.removeCallbacks(it) }
            sampleRunnable = null
            handler = null

            handlerThread?.quitSafely()
            handlerThread = null
            lastFps = null
            lastFpsAt = 0L
            cachedLayer = null
            cachedLayerPackage = null
            noGameSince = 0L
            FpsOverlay.dismiss()
        }
    }

    private fun isCurrentRun(runGeneration: Long): Boolean = synchronized(lock) { running && generation == runGeneration }

    private fun dismissIfCurrent(runGeneration: Long) = synchronized(lock) {
        if (running && generation == runGeneration) FpsOverlay.dismiss()
    }

    /** Counts wakeups and monitor-thread CPU time; this is not a battery-power estimate. */
    fun diagnostics(): String = synchronized(lock) {
        val end = if (running || measurementStoppedAt == 0L) System.currentTimeMillis() else measurementStoppedAt
        val elapsed = if (measurementStartedAt == 0L) 0L else (end - measurementStartedAt).coerceAtLeast(0L) / 1000L
        "FPS monitor: ${if (running) "running" else "stopped"} · $sampleCount wakeups ($disabledSampleCount with overlay off) · ${sampleCpuNanos / 1_000_000L} ms thread CPU over ${elapsed}s. Battery impact is not measured."
    }

    private fun sample(runGeneration: Long) {
        val context = App.appContext ?: return
        val config = App.config.data

        if (!config.fpsOverlayEnabled) {
            dismissIfCurrent(runGeneration)
            return
        }

        if (!Settings.canDrawOverlays(context)) {
            dismissIfCurrent(runGeneration)
            return
        }

        val now = System.currentTimeMillis()
        val details = PerformanceHudRules.formatDetails(readBatteryPercent(context), ExperienceSessionBus.activeSessionElapsedMillis())
        val rootAvailable = runCatching {
            RootShell.isRootGranted() && (config.useRootAccess || com.chevstrap.rbx.utility.PrivilegedShell.isGranted())
        }.getOrDefault(false)
        val sessionActiveBeforeProcessCheck = ExperienceSessionBus.hasActiveSession()
        val graceExpired = synchronized(lock) { noGameSince > 0L && now - noGameSince >= SESSION_LOSS_GRACE_MS }
        if (!graceExpired && (rootAvailable || sessionActiveBeforeProcessCheck)) FpsOverlay.show(context, null, details, config.fpsOverlayPosition)
        val packageName = if (rootAvailable) activeRobloxPackage() else null
        val sessionActive = ExperienceSessionBus.hasActiveSession()
        val gameDetected = packageName != null || sessionActive
        val shouldDismiss = synchronized(lock) {
            if (!running || generation != runGeneration) return
            if (gameDetected) {
                noGameSince = 0L
                false
            } else {
                if (noGameSince == 0L) noGameSince = now
                now - noGameSince >= SESSION_LOSS_GRACE_MS
            }
        }
        if (shouldDismiss) {
            dismissIfCurrent(runGeneration)
            return
        }
        if (!gameDetected) return

        val initialFps = synchronized(lock) {
            if (packageName != null) lastFps?.takeIf { now - lastFpsAt < LAST_FPS_TTL_MS } else null
        }
        // Draw battery/session information before the privileged FPS query completes.
        FpsOverlay.show(context, initialFps, details, config.fpsOverlayPosition)
        if (packageName == null) return

        val fps = runCatching { readFps(packageName) }.getOrNull()
        val displayFps = synchronized(lock) {
            if (!running || generation != runGeneration) return
            if (fps != null) {
                lastFps = fps
                lastFpsAt = now
            }
            fps ?: lastFps?.takeIf { now - lastFpsAt < LAST_FPS_TTL_MS }
        }

        synchronized(lock) {
            if (running && generation == runGeneration && App.config.data.fpsOverlayEnabled) {
                FpsOverlay.show(context, displayFps, details, config.fpsOverlayPosition)
            }
        }
    }

    private fun readBatteryPercent(context: android.content.Context): Int? = try {
        val manager = context.getSystemService(android.content.Context.BATTERY_SERVICE) as? BatteryManager
        manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
    } catch (_: Exception) {
        null
    }

    private fun activeRobloxPackage(): String? {
        val processes = runCatching { RootShell.execAsRoot("ps -A", 3_000L) }.getOrNull() ?: return null
        if (processes.exitCode != 0 || processes.stdout.isBlank()) return null
        val runningLines = processes.stdout.lineSequence().filter { it.isNotBlank() }.toList()
        return CommonAppData.KNOWN_ROBLOX_PACKAGES.firstOrNull { packageName ->
            runningLines.any { line ->
                line.split(Regex("\\s+")).any { process -> process == packageName || process.startsWith("$packageName:") }
            }
        }
    }

    private fun readFps(packageName: String): String? {
        if (cachedLayerPackage != packageName) {
            cachedLayer = null
            cachedLayerPackage = packageName
        }

        val layerList = RootShell.execAsRoot(
            "dumpsys SurfaceFlinger --list",
            4_000L
        )

        if (layerList.exitCode != 0) {
            return null
        }

        val layers = parseLayerNames(layerList.stdout)
        if (layers.isEmpty()) {
            return null
        }

        val prioritized = layers.sortedByDescending { layerPriority(it, packageName) }
        val targets = prioritized.filter { isTargetLayer(it, packageName) }
        val candidates = (targets + prioritized.filter { !isTargetLayer(it, packageName) })
            .distinct()

        val ordered = mutableListOf<String>()
        cachedLayer?.takeIf { it in candidates }?.let { ordered.add(it) }
        candidates.filter { it !in ordered }.forEach { ordered.add(it) }

        for (layer in ordered.take(MAX_LAYERS)) {
            if (cachedLayer != layer) {
                RootShell.execAsRoot(
                    "dumpsys SurfaceFlinger --latency-clear ${RootShell.esc(layer)}",
                    2_000L
                )
                cachedLayer = layer
            }

            val latency = RootShell.execAsRoot(
                "dumpsys SurfaceFlinger --latency ${RootShell.esc(layer)}",
                2_500L
            )

            val fps = parseLatency(latency.stdout)
            if (fps != null) {
                return fps
            }
        }

        return null
    }

    private fun parseLayerNames(output: String): List<String> {
        return output.lineSequence()
            .map { normalizeLayerName(it) }
            .filter { it.isNotEmpty() && isUsefulLayer(it) }
            .distinct()
            .toList()
    }

    private fun normalizeLayerName(raw: String): String {
        var name = raw.trim()

        for (wrapper in listOf("RequestedLayerState{", "LayerState{", "Layer{")) {
            val index = name.indexOf(wrapper)
            if (index >= 0) {
                name = name.substring(index + wrapper.length)
                break
            }
        }

        val parentIndex = name.indexOf(" parentId=")
        if (parentIndex >= 0) {
            name = name.substring(0, parentIndex)
        }

        val closeIndex = name.indexOf('}')
        if (closeIndex >= 0) {
            name = name.substring(0, closeIndex)
        }

        return name.trim()
    }

    private fun isUsefulLayer(name: String): Boolean {
        val lower = name.lowercase()
        val ignored = listOf(
            "statusbar",
            "navigationbar",
            "wallpaper",
            "inputmethod",
            "toast",
            "popupwindow",
            "surfaceflinger",
            "keyguard",
            "sysui",
            "display",
            "parentid=",
            "requestedlayerstate"
        )

        return ignored.none { lower.contains(it) }
    }

    private fun isTargetLayer(name: String, packageName: String): Boolean {
        return name.contains(packageName, ignoreCase = true) ||
                name.contains("roblox", ignoreCase = true)
    }

    private fun layerPriority(name: String, packageName: String): Int {
        val lower = name.lowercase()

        var score = 0
        if (lower.contains(packageName.lowercase())) {
            score += 8
        }
        if (lower.contains("roblox")) {
            score += 6
        }
        if (lower.contains("surfaceview")) {
            score += 5
        }
        if (lower.contains("game")) {
            score += 4
        }
        if (lower.contains("activity")) {
            score += 3
        }
        if (lower.contains("blast")) {
            score += 1
        }
        if (name.contains('#')) {
            score += 1
        }

        return score
    }

    private fun parseLatency(output: String): String? {
        val timestamps = mutableListOf<Long>()

        for (line in output.lineSequence()) {
            val columns = line.trim()
                .split(Regex("\\s+"))
                .mapNotNull { it.toLongOrNull() }

            if (columns.size < 2) {
                continue
            }

            val timestamp = listOfNotNull(
                columns.getOrNull(1),
                columns.getOrNull(2),
                columns.getOrNull(0)
            ).firstOrNull { isValidTimestamp(it) } ?: continue

            timestamps.add(timestamp)
        }

        return fpsFromTimestamps(timestamps)
    }

    private fun isValidTimestamp(value: Long): Boolean {
        return value > 0L && value < 9_000_000_000_000_000_000L
    }

    private fun fpsFromTimestamps(timestamps: List<Long>): String? {
        val samples = timestamps
            .distinct()
            .sorted()
            .takeLast(MAX_SAMPLES)

        if (samples.size < 4) {
            return null
        }

        val span = samples.last() - samples.first()
        if (span <= 0L) {
            return null
        }

        val fps = (samples.size - 1) * NANOS_PER_SECOND / span.toDouble()
        return if (fps in 1.0..300.0) {
            String.format(Locale.US, "%.1f", fps)
        } else {
            null
        }
    }
}
