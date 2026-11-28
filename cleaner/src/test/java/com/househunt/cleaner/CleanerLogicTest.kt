package com.househunt.cleaner

import com.househunt.cleaner.logic.BkTree
import com.househunt.cleaner.logic.SizeIndex
import com.househunt.cleaner.logic.TrashStore
import com.househunt.cleaner.logic.chooseKeepPath
import com.househunt.cleaner.logic.classifyForCleanup
import com.househunt.cleaner.logic.clusterPhotos
import com.househunt.cleaner.logic.dHash9x8
import com.househunt.cleaner.logic.groupHashed
import com.househunt.cleaner.logic.hamming
import com.househunt.cleaner.logic.mapGroupsParallel
import com.househunt.cleaner.logic.mapParallel
import com.househunt.cleaner.logic.pathScore
import com.househunt.cleaner.logic.sha256
import com.househunt.cleaner.model.AdviceLevel
import com.househunt.cleaner.model.CleanTag
import com.househunt.cleaner.model.DuplicateFile
import com.househunt.cleaner.model.FileKind
import com.househunt.cleaner.model.PhotoSig
import java.io.File
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanerLogicTest {
    @Test
    fun dHashSetsEveryBitWhenLeftIsBrighter() {
        val gray = IntArray(72)
        for (y in 0 until 8) {
            for (x in 0 until 9) gray[y * 9 + x] = 90 - x
        }
        assertEquals(-1L, dHash9x8(gray))
        assertEquals(64, hamming(-1L, 0L))
    }

    @Test
    fun bkTreeMatchesBruteForce() {
        val random = Random(7)
        val hashes = LongArray(160) { random.nextLong() }
        val tree = BkTree()
        hashes.forEachIndexed { index, hash -> tree.add(hash, index) }
        val threshold = 6
        for (i in hashes.indices) {
            val hits = mutableListOf<Int>()
            tree.search(hashes[i], threshold, hits)
            val brute = hashes.indices.filter { hamming(hashes[it], hashes[i]) <= threshold }.toSet()
            assertEquals(brute, hits.toSet())
        }
    }

    @Test
    fun similarPhotosClusterTransitively() {
        val sigs = listOf(
            photo("a", 0L),
            photo("b", 1L),
            photo("c", 3L),
            photo("far", -1L xor 7L),
        )
        val groups = clusterPhotos(sigs, threshold = 2)
        assertEquals(1, groups.size)
        assertEquals(3, groups.first().members.size)
        assertTrue(groups.first().members.none { it.path == "far" })
    }

    @Test
    fun keepPrefersCameraOverChatCopy() {
        val camera = DuplicateFile("/storage/emulated/0/DCIM/Camera/IMG_1.jpg", 10, 10, FileKind.PHOTO)
        val chat = DuplicateFile("/storage/emulated/0/WhatsApp/Media/IMG_1.jpg", 10, 5, FileKind.PHOTO)
        val copy = DuplicateFile("/storage/emulated/0/DCIM/Camera/IMG_1 (1).jpg", 10, 20, FileKind.PHOTO)
        assertTrue(pathScore(camera.path) > pathScore(chat.path))
        assertEquals(camera.path, chooseKeepPath(listOf(chat, copy, camera)))
    }

    @Test
    fun cleanupMarksApkSafeAndLeavesCameraAlone() {
        val now = 1_800_000_000_000L
        val apk = classifyForCleanup("/storage/Download/app.apk", 5_000_000, now, now)
        assertNotNull(apk)
        assertEquals(AdviceLevel.SAFE, apk!!.level)
        assertEquals(CleanTag.APK, apk.tag)
        val camera = classifyForCleanup("/storage/DCIM/Camera/IMG.jpg", 400L * 1024 * 1024, now - 86_400_000L * 400, now)
        assertNull(camera)
    }

    @Test
    fun sizeIndexOnlyReturnsRepeatedSizes() {
        val index = SizeIndex()
        index.add(10, "a")
        index.add(11, "b")
        index.add(10, "c")
        index.add(0, "empty")
        val groups = index.duplicateCandidates()
        assertEquals(1, groups.size)
        assertEquals(setOf("a", "c"), groups.first().toSet())
    }

    @Test
    fun sha256GroupsIdenticalFilesAndSeparatesSamePrefix() {
        val dir = tempDir()
        val one = File(dir, "one.pdf").apply { writeBytes(ByteArray(80) { 1 }) }
        val two = File(dir, "two.pdf").apply { writeBytes(ByteArray(80) { 1 }) }
        val other = File(dir, "other.docx").apply { writeBytes(ByteArray(80) { 2 }) }
        val hashed = listOf(one, two, other).map { file ->
            com.househunt.cleaner.logic.HashedPath(file, sha256(file)!!, null)
        }
        val groups = groupHashed(hashed)
        assertEquals(1, groups.size)
        assertEquals(setOf(one.absolutePath, two.absolutePath), groups.first().files.map { it.absolutePath }.toSet())
    }

    @Test
    fun parallelMapKeepsOrderAndUsesMoreThanOneThread() = runBlocking {
        val threads = ConcurrentHashMap.newKeySet<String>()
        val values = mapParallel(
            items = (0 until 12).toList(),
            parallelism = 4,
            dispatcher = Dispatchers.IO,
            snapshotEvery = 4,
        ) { value ->
            threads.add(Thread.currentThread().name)
            Thread.sleep(40)
            value * 2
        }
        assertEquals((0 until 12).map { it * 2 }, values)
        assertTrue(threads.size > 1)
    }

    @Test
    fun parallelGroupsStayInOrderWhenALaterGroupFinishesFirst() = runBlocking {
        val dir = tempDir()
        val slowA = File(dir, "a-slow.bin").apply { writeBytes(ByteArray(32) { 1 }) }
        val slowB = File(dir, "b-slow.bin").apply { writeBytes(ByteArray(32) { 1 }) }
        val fastA = File(dir, "a-fast.bin").apply { writeBytes(ByteArray(32) { 2 }) }
        val fastB = File(dir, "b-fast.bin").apply { writeBytes(ByteArray(32) { 2 }) }
        val published = ArrayList<Set<String>>()
        mapGroupsParallel(
            groups = listOf(
                listOf(slowA.absolutePath, slowB.absolutePath),
                listOf(fastA.absolutePath, fastB.absolutePath),
            ),
            parallelism = 4,
            transform = { path ->
                if (path.contains("slow")) Thread.sleep(80)
                val file = File(path)
                com.househunt.cleaner.logic.HashedPath(file, sha256(file)!!, null)
            },
            onGroup = { _, values, _, _ ->
                published.add(values.map { it.file.name }.toSet())
            },
        )
        assertEquals(2, published.size)
        assertEquals(setOf("a-slow.bin", "b-slow.bin"), published[0])
        assertEquals(setOf("a-fast.bin", "b-fast.bin"), published[1])
        assertEquals(1, groupHashed(
            listOf(slowA, slowB).map { file ->
                com.househunt.cleaner.logic.HashedPath(file, sha256(file)!!, null)
            },
        ).size)
    }

    @Test
    fun trashMoveRestoresBytes() {
        val dir = tempDir()
        val root = File(dir, "trash").apply { mkdirs() }
        val source = File(dir, "notes.txt").apply { writeText("keep me") }
        val original = source.absolutePath
        val outcome = TrashStore.moveAll(root, listOf(original))
        assertEquals(1, outcome.moved.size)
        assertTrue(outcome.failed.isEmpty())
        assertTrue(!File(original).exists())
        val loaded = TrashStore.load(root)
        assertEquals(1, loaded.size)
        val restored = TrashStore.restore(root, loaded.map { it.id }.toSet())
        assertEquals(1, restored.first)
        assertEquals("keep me", File(original).readText())
        assertTrue(TrashStore.load(root).isEmpty())
    }

    private fun photo(path: String, hash: Long) = PhotoSig(path, hash, 100, 100, 10, 1)

    private fun tempDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "clearwell-" + System.nanoTime())
        dir.mkdirs()
        dir.deleteOnExit()
        return dir
    }
}
