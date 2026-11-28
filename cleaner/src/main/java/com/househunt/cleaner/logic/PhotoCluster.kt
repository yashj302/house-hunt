package com.househunt.cleaner.logic

import com.househunt.cleaner.model.PhotoSig
import com.househunt.cleaner.model.SimilarGroup

fun clusterPhotos(sigs: List<PhotoSig>, threshold: Int): List<SimilarGroup> {
    if (sigs.size < 2) return emptyList()
    val safeThreshold = threshold.coerceIn(0, 16)
    val parent = IntArray(sigs.size) { it }

    fun find(index: Int): Int {
        var cursor = index
        while (parent[cursor] != cursor) {
            parent[cursor] = parent[parent[cursor]]
            cursor = parent[cursor]
        }
        return cursor
    }

    fun union(a: Int, b: Int) {
        val pa = find(a)
        val pb = find(b)
        if (pa != pb) parent[pb] = pa
    }

    val tree = BkTree()
    for (i in sigs.indices) {
        val hits = ArrayList<Int>()
        tree.search(sigs[i].hash, safeThreshold, hits)
        for (hit in hits) {
            if (hit != i) union(i, hit)
        }
        tree.add(sigs[i].hash, i)
    }

    val buckets = HashMap<Int, MutableList<Int>>()
    for (i in sigs.indices) {
        buckets.getOrPut(find(i)) { ArrayList() }.add(i)
    }
    return buckets.values
        .filter { it.size > 1 }
        .map { indexes ->
            val members = indexes.map { sigs[it] }
            SimilarGroup(members = members, keepPath = chooseKeepPhoto(members).path)
        }
        .sortedByDescending { it.wasteBytes }
}
