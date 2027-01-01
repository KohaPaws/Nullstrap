package com.chevstrap.rbx.utility

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.chevstrap.rbx.appDirectories.RobloxClientData
import java.util.Locale

object DeviceDiagnostics {
    fun report(context: Context): String {
        val app = context.applicationContext
        val lines = mutableListOf<String>()
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_device, Build.MANUFACTURER, Build.MODEL)
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_android, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() }?.let { lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_soc, it) }
        }
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_ram, memory(app))
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_storage, storage())
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_refresh, refreshRates(app))
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_battery, battery(app))
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_network, network(app))
        val packageName = RobloxClientData().executablePackage
        val client = runCatching { app.packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        val clientState = if (client == null) "not installed" else "installed (${client.versionName.orEmpty()})"
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_roblox, clientState)
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_privilege, FlagTweaks.refreshMode().name)
        lines += app.getString(com.chevstrap.rbx.R.string.diagnostics_ping)
        return lines.joinToString("\n")
    }

    private fun memory(context: Context): String = try {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        "${formatBytes(info.availMem)} free / ${formatBytes(info.totalMem)} total"
    } catch (_: Exception) { "unavailable" }

    private fun storage(): String = try {
        val stats = StatFs(Environment.getDataDirectory().absolutePath)
        formatBytes(stats.availableBytes)
    } catch (_: Exception) { "unavailable" }

    private fun refreshRates(context: Context): String = try {
        val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val rates = manager.displays.map { it.refreshRate.toInt() }.filter { it > 0 }.distinct().sorted()
        if (rates.isEmpty()) "unavailable" else rates.joinToString(" / ") { "$it Hz" }
    } catch (_: Exception) { "unavailable" }

    private fun battery(context: Context): String = try {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val percent = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        val sticky = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.1f°C", it / 10f) }
        listOfNotNull(percent?.let { "$it%" }, temp).joinToString(" · ").ifBlank { "unavailable" }
    } catch (_: Exception) { "unavailable" }

    private fun network(context: Context): String = try {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.activeNetwork?.let(manager::getNetworkCapabilities) ?: return "offline"
        val kind = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
        "$kind${if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) " · internet validated" else " · limited"}"
    } catch (_: Exception) { "unavailable" }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit])
    }
}
