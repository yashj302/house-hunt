package com.househunt.cleaner.logic

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * How many files to read at once. Capped so a scan cannot open dozens of large
 * files on phone storage at the same time.
 */
fun scanParallelism(): Int {
    return Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
}

/**
 * Runs [transform] on a pool of [parallelism] workers.
 * [onSnapshot] is serialized and sees successes so far in input order.
 */
suspend fun <T, R> mapParallel(
    items: List<T>,
    parallelism: Int = scanParallelism(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    snapshotEvery: Int = parallelism.coerceAtLeast(1),
    onSnapshot: (done: Int, total: Int, latest: T, finished: List<R>) -> Unit = { _, _, _, _ -> },
    transform: suspend (T) -> R?,
): List<R> {
    if (items.isEmpty()) return emptyList()
    val cadence = snapshotEvery.coerceAtLeast(1)
    val results = arrayOfNulls<Any>(items.size)
    val finished = BooleanArray(items.size)
    val lock = Any()
    var published = 0
    runWorkers(items.size, parallelism, dispatcher) { index ->
        val value = transform(items[index])
        synchronized(lock) {
            results[index] = value
            finished[index] = true
            val done = ++published
            if (done == items.size || done % cadence == 0) {
                onSnapshot(done, items.size, items[index], finishedSoFar(items.size, finished, results))
            }
        }
    }
    return finishedSoFar(items.size, finished, results)
}

/**
 * Processes every item in [groups] on one shared pool.
 * [onGroup] runs in group order after that group's items have all finished.
 * Returns how many items transformed to null.
 */
suspend fun <T, R> mapGroupsParallel(
    groups: List<List<T>>,
    parallelism: Int = scanParallelism(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    onProgress: (done: Int, total: Int, latest: T) -> Unit = { _, _, _ -> },
    onGroup: (index: Int, values: List<R>, done: Int, total: Int) -> Unit = { _, _, _, _ -> },
    transform: suspend (T) -> R?,
): Int {
    val total = groups.sumOf { it.size }
    if (total == 0) return 0
    val flat = ArrayList<T>(total)
    val groupOf = IntArray(total)
    var cursor = 0
    for ((groupIndex, items) in groups.withIndex()) {
        for (item in items) {
            flat.add(item)
            groupOf[cursor++] = groupIndex
        }
    }
    val results = arrayOfNulls<Any>(total)
    val filled = IntArray(groups.size)
    val ready = BooleanArray(groups.size)
    val lock = Any()
    var published = 0
    var nextGroup = 0
    var skipped = 0
    while (nextGroup < groups.size && groups[nextGroup].isEmpty()) nextGroup++
    runWorkers(total, parallelism, dispatcher) { index ->
        val value = transform(flat[index])
        val groupIndex = groupOf[index]
        synchronized(lock) {
            results[index] = value
            if (value == null) skipped++
            val done = ++published
            filled[groupIndex]++
            val completed = ArrayList<Pair<Int, List<R>>>()
            if (filled[groupIndex] == groups[groupIndex].size) {
                ready[groupIndex] = true
                while (nextGroup < groups.size && (ready[nextGroup] || groups[nextGroup].isEmpty())) {
                    if (groups[nextGroup].isNotEmpty()) {
                        completed.add(nextGroup to groupValues(groups, nextGroup, results))
                    }
                    nextGroup++
                }
            }
            if (done % 3 == 0 || done == total || completed.isNotEmpty()) {
                onProgress(done, total, flat[index])
            }
            for ((readyIndex, values) in completed) {
                onGroup(readyIndex, values, done, total)
            }
        }
    }
    return synchronized(lock) { skipped }
}

private fun <R> finishedSoFar(size: Int, finished: BooleanArray, results: Array<Any?>): List<R> {
    val out = ArrayList<R>()
    for (index in 0 until size) {
        if (!finished[index]) continue
        @Suppress("UNCHECKED_CAST")
        (results[index] as R?)?.let(out::add)
    }
    return out
}

private fun <T, R> groupValues(groups: List<List<T>>, groupIndex: Int, results: Array<Any?>): List<R> {
    var start = 0
    for (index in 0 until groupIndex) start += groups[index].size
    val out = ArrayList<R>(groups[groupIndex].size)
    for (offset in groups[groupIndex].indices) {
        @Suppress("UNCHECKED_CAST")
        (results[start + offset] as R?)?.let(out::add)
    }
    return out
}

private suspend fun runWorkers(
    count: Int,
    parallelism: Int,
    dispatcher: CoroutineDispatcher,
    task: suspend (index: Int) -> Unit,
) {
    val width = parallelism.coerceIn(1, count)
    coroutineScope {
        val work = Channel<Int>(Channel.UNLIMITED)
        repeat(width) {
            launch(dispatcher) {
                for (index in work) {
                    coroutineContext.ensureActive()
                    task(index)
                }
            }
        }
        for (index in 0 until count) {
            coroutineContext.ensureActive()
            work.send(index)
        }
        work.close()
    }
}
