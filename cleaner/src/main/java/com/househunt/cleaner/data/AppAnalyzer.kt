package com.househunt.cleaner.data

import android.app.usage.StorageStats
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.househunt.cleaner.logic.formatBytes
import com.househunt.cleaner.logic.formatDuration
import com.househunt.cleaner.model.AppInsight
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object AppAnalyzer {
    private const val WINDOW_MS = 180L * 24L * 60L * 60L * 1000L
    private val gate = Mutex()
    private var worker = newWorker()

    suspend fun load(context: Context, onProgress: (Int, Int, String) -> Unit): List<AppInsight> {
        return gate.withLock {
            val pm = context.packageManager
            onProgress(0, 0, "Usage history")
            val installed = installedApps(pm)
            val launchers = launcherPackages(pm)
            val usageGranted = PermissionCenter.hasUsage(context)
            val usage = if (usageGranted) readUsage(context) else emptyMap()
            val statsManager = context.getSystemService(StorageStatsManager::class.java)
            val result = ArrayList<AppInsight>(installed.size)
            installed.forEachIndexed { index, info ->
                coroutineContext.ensureActive()
                val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
                onProgress(index, installed.size, label)
                val hasLauncher = info.packageName in launchers
                result.add(
                    inspect(
                        statsManager = statsManager,
                        info = info,
                        label = label,
                        hasLauncher = hasLauncher,
                        usage = usage[info.packageName],
                        usageGranted = usageGranted,
                    ),
                )
            }
            onProgress(installed.size, installed.size, "Done")
            result.sortedByDescending { it.totalBytes }
        }
    }

    private fun inspect(
        statsManager: StorageStatsManager,
        info: ApplicationInfo,
        label: String,
        hasLauncher: Boolean,
        usage: UsageAgg?,
        usageGranted: Boolean,
    ): AppInsight {
        val pkg = info.packageName
        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        var apkBytes = apkSize(info)
        var dataBytes = 0L
        var cacheBytes = 0L
        var dataKnown = false
        // Storage stats are a blocking system call. Skip packages with no launcher
        // (there are hundreds) and abandon any single call that does not return quickly.
        if (usageGranted && hasLauncher) {
            val stats = statsFor(statsManager, pkg)
            if (stats != null) {
                apkBytes = stats.appBytes.coerceAtLeast(0L)
                dataBytes = stats.dataBytes.coerceAtLeast(0L)
                cacheBytes = stats.cacheBytes.coerceAtLeast(0L)
                dataKnown = true
            }
        }
        val lastUsed = usage?.last ?: 0L
        val foreground = usage?.foreground ?: 0L
        val launches = usage?.launches ?: 0
        return AppInsight(
            packageName = pkg,
            label = label,
            isSystem = isSystem,
            hasLauncher = hasLauncher,
            apkBytes = apkBytes,
            dataBytes = dataBytes,
            cacheBytes = cacheBytes,
            dataKnown = dataKnown,
            lastUsed = lastUsed,
            foregroundMs = foreground,
            launches = launches,
            advice = advice(
                isSystem = isSystem,
                hasLauncher = hasLauncher,
                usageGranted = usageGranted,
                dataKnown = dataKnown,
                apkBytes = apkBytes,
                dataBytes = dataBytes,
                cacheBytes = cacheBytes,
                lastUsed = lastUsed,
                foreground = foreground,
            ),
        )
    }

    private fun advice(
        isSystem: Boolean,
        hasLauncher: Boolean,
        usageGranted: Boolean,
        dataKnown: Boolean,
        apkBytes: Long,
        dataBytes: Long,
        cacheBytes: Long,
        lastUsed: Long,
        foreground: Long,
    ): String {
        if (!usageGranted) {
            return "Grant usage access to see when this was last opened, how often it runs, and how much data it keeps."
        }
        if (!hasLauncher && isSystem) {
            return "System or background component. Leave it unless you know you do not need it."
        }
        val total = apkBytes + if (dataKnown) dataBytes else 0L
        if (lastUsed <= 0L && foreground <= 0L) {
            val sizeBit = if (dataKnown) {
                " It is holding ${formatBytes(total)}, which includes its data."
            } else {
                " Install size is ${formatBytes(apkBytes)}."
            }
            return "Not opened in the last 6 months.$sizeBit Uninstalling is what removes the app and its data."
        }
        if (dataKnown && cacheBytes >= 80L * 1024L * 1024L) {
            return "Cache is ${formatBytes(cacheBytes)}. Android only lets you clear another app's cache from its system settings: App settings, Storage, Clear cache."
        }
        if (foreground < 60_000L && total >= 200L * 1024L * 1024L) {
            return "Barely used in 6 months and it is large (${formatBytes(total)}). Uninstall it if you do not need the app or its data."
        }
        if (foreground < 20 * 60_000L) {
            return "Light use over 6 months (${formatDuration(foreground)}). Keep it if you still want it. Data can only be removed by uninstalling."
        }
        return "Used ${formatDuration(foreground)} in the last 6 months. Worth keeping. Cache can be cleared from system settings if you want a little space back."
    }

    private fun readUsage(context: Context): Map<String, UsageAgg> {
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val end = System.currentTimeMillis()
        val start = end - WINDOW_MS
        val aggregated = callBounded(8_000L) {
            try {
                manager.queryAndAggregateUsageStats(start, end)
            } catch (_: SecurityException) {
                emptyMap()
            }
        } ?: return emptyMap()
        val map = HashMap<String, UsageAgg>(aggregated.size)
        for ((pkg, stat) in aggregated) {
            map[pkg] = UsageAgg().apply {
                last = stat.lastTimeUsed
                foreground = stat.totalTimeInForeground
            }
        }
        return map
    }

    private fun statsFor(manager: StorageStatsManager, packageName: String): StorageStats? {
        return callBounded(1_200L) {
            try {
                manager.queryStatsForPackage(
                    StorageManager.UUID_DEFAULT,
                    packageName,
                    Process.myUserHandle(),
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun <T> callBounded(timeoutMs: Long, block: () -> T): T? {
        val future = worker.submit<T> { block() }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            worker.shutdownNow()
            worker = newWorker()
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun launcherPackages(pm: PackageManager): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return activities.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    private fun newWorker() = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "clearwell-apps").apply { isDaemon = true }
    }

    private fun installedApps(pm: PackageManager): List<ApplicationInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
    }

    private fun apkSize(info: ApplicationInfo): Long {
        var total = info.sourceDir?.let { path -> File(path).length() } ?: 0L
        info.splitSourceDirs?.forEach { path -> total += File(path).length() }
        return total
    }

    private class UsageAgg {
        var last: Long = 0L
        var foreground: Long = 0L
        var launches: Int = 0
    }
}
