package com.househunt.cleaner.data

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import com.househunt.cleaner.model.BoostResult
import com.househunt.cleaner.model.MemorySnapshot
import com.househunt.cleaner.model.ProcessUse

object MemoryAnalyzer {
    fun snapshot(context: Context): MemorySnapshot {
        val manager = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        val running = manager.runningAppProcesses.orEmpty()
        val pids = running.map { it.pid }.toIntArray()
        val memories = if (pids.isEmpty()) emptyArray() else manager.getProcessMemoryInfo(pids)
        val pm = context.packageManager
        val processes = running.mapIndexed { index, proc ->
            val pkg = proc.pkgList?.firstOrNull() ?: proc.processName.orEmpty()
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                proc.processName ?: pkg
            }
            val pss = memories.getOrNull(index)?.totalPss?.toLong()?.times(1024L) ?: 0L
            ProcessUse(
                packageName = pkg,
                label = label,
                pssBytes = pss,
                importance = proc.importance,
            )
        }.sortedByDescending { it.pssBytes }
        return MemorySnapshot(
            totalBytes = info.totalMem.coerceAtLeast(0L),
            availableBytes = info.availMem.coerceAtLeast(0L),
            thresholdBytes = info.threshold.coerceAtLeast(0L),
            lowMemory = info.lowMemory,
            processes = processes,
        )
    }

    fun boost(context: Context): BoostResult {
        val before = snapshot(context)
        val manager = context.getSystemService(ActivityManager::class.java)
        var targets = 0
        for (proc in manager.runningAppProcesses.orEmpty()) {
            if (proc.importance < ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED) continue
            if (proc.uid < Process.FIRST_APPLICATION_UID) continue
            for (pkg in proc.pkgList.orEmpty()) {
                if (pkg == context.packageName) continue
                try {
                    manager.killBackgroundProcesses(pkg)
                    targets++
                } catch (_: SecurityException) {
                    // The platform can refuse this even when the permission is declared.
                }
            }
        }
        val cleared = clearOwnCache(context)
        System.gc()
        try {
            Thread.sleep(350)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        val after = snapshot(context)
        return BoostResult(
            beforeAvailable = before.availableBytes,
            afterAvailable = after.availableBytes,
            targets = targets,
            clearedCacheBytes = cleared,
        )
    }

    private fun clearOwnCache(context: Context): Long {
        var freed = 0L
        val dirs = listOfNotNull(context.cacheDir, context.codeCacheDir, context.externalCacheDir)
        for (dir in dirs) {
            val children = dir.listFiles() ?: continue
            for (child in children) {
                freed += bytesOf(child)
                child.deleteRecursively()
            }
        }
        return freed
    }

    private fun bytesOf(file: java.io.File): Long {
        if (file.isFile) return file.length()
        val children = file.listFiles() ?: return 0L
        var total = 0L
        for (child in children) total += bytesOf(child)
        return total
    }
}
