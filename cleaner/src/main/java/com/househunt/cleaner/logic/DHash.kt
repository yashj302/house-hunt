package com.househunt.cleaner.logic

fun dHash9x8(grayRowMajor: IntArray): Long {
    require(grayRowMajor.size == 72) { "dHash expects 9x8 grayscale samples" }
    var hash = 0L
    var bit = 0
    for (y in 0 until 8) {
        val row = y * 9
        for (x in 0 until 8) {
            if (grayRowMajor[row + x] > grayRowMajor[row + x + 1]) {
                hash = hash or (1L shl bit)
            }
            bit++
        }
    }
    return hash
}

fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

/**
 * Hamming BK-tree. Search walks an explicit stack so a large photo library
 * cannot blow the call stack.
 */
class BkTree {
    private class Node(val hash: Long, val index: Int) {
        val children = HashMap<Int, Node>()
    }

    private var root: Node? = null

    fun add(hash: Long, index: Int) {
        val node = Node(hash, index)
        var cursor = root
        if (cursor == null) {
            root = node
            return
        }
        while (true) {
            val here = cursor ?: return
            val dist = hamming(here.hash, hash)
            val child = here.children[dist]
            if (child == null) {
                here.children[dist] = node
                return
            }
            cursor = child
        }
    }

    fun search(hash: Long, maxDist: Int, out: MutableList<Int>) {
        val start = root ?: return
        val stack = ArrayDeque<Node>()
        stack.add(start)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            val dist = hamming(node.hash, hash)
            if (dist <= maxDist) out.add(node.index)
            val from = dist - maxDist
            val to = dist + maxDist
            for ((edge, child) in node.children) {
                if (edge in from..to) stack.add(child)
            }
        }
    }
}
