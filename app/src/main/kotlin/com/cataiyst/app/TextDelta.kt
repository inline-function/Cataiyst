package com.cataiyst.app

/**
 * Added/removed line counts by stripping the shared head and tail. The same coarse measure the
 * timeline uses for a write row; here it answers "how different is the disk from my buffer" before
 * a person picks one of the two.
 */
internal object TextDelta {
    fun lineDelta(before: String, after: String): Pair<Int, Int> {
        val a = before.split('\n')
        val b = after.split('\n')
        var head = 0
        while (head < a.size && head < b.size && a[head] == b[head]) head++
        var tail = 0
        while (tail < a.size - head && tail < b.size - head &&
            a[a.size - 1 - tail] == b[b.size - 1 - tail]
        ) tail++
        return (b.size - head - tail).coerceAtLeast(0) to (a.size - head - tail).coerceAtLeast(0)
    }
}
