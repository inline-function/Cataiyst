package com.cataiyst.app.core

/**
 * Slash-separated glob with `*` (one segment) and `**` (zero or more segments).
 *
 * Negation is intentionally absent: these patterns declare ownership, and an
 * ownership rule that can subtract is a rule two callers cannot agree on.
 */
class PathPattern(val spec: String) {

    private val segments: List<String> = spec.trimStart('/').split('/').filter { it.isNotEmpty() }

    init {
        for (i in 1 until segments.size) {
            require(!(segments[i] == "**" && segments[i - 1] == "**")) {
                "consecutive ** in \"$spec\" is redundant; collapse it"
            }
        }
    }

    fun matches(path: String): Boolean = match(segments, path.trimStart('/').split('/'))

    /**
     * Conservative overlap test: it may report overlap for genuinely disjoint
     * patterns (`src/a*` vs `src/b*` matches on the empty-glob case), never the
     * reverse. Erring this way only forces a manager to add an ordering edge,
     * which is cheap and safe.
     */
    fun overlaps(other: PathPattern): Boolean = overlap(segments, other.segments)

    private fun match(pattern: List<String>, parts: List<String>): Boolean = when {
        pattern.isEmpty() -> parts.isEmpty()
        pattern.first() == "**" ->
            match(pattern.drop(1), parts) ||
                (parts.isNotEmpty() && match(pattern, parts.drop(1)))
        parts.isEmpty() -> false
        matchSegment(pattern.first(), parts.first()) -> match(pattern.drop(1), parts.drop(1))
        else -> false
    }

    /** Every step consumes a segment from at least one side, so this terminates. */
    private fun overlap(left: List<String>, right: List<String>): Boolean = when {
        left.isEmpty() && right.isEmpty() -> true
        // `**` matches zero segments, so dropping it is always an option; the second
        // branch is the only one that consumes from the other side, and both shrink.
        left.firstOrNull() == "**" ->
            overlap(left.drop(1), right) ||
                (right.isNotEmpty() && overlap(left, right.drop(1)))
        right.firstOrNull() == "**" ->
            overlap(left, right.drop(1)) ||
                (left.isNotEmpty() && overlap(left.drop(1), right))
        left.isEmpty() || right.isEmpty() -> false
        else -> compatible(left.first(), right.first()) && overlap(left.drop(1), right.drop(1))
    }

    private fun compatible(a: String, b: String): Boolean = when {
        a == b -> true
        a == "*" || b == "*" -> true
        // Conservative on purpose: a wildcard inside a segment, or one segment being a
        // prefix of the other, may still collide. Reporting overlap only costs an edge.
        a.contains('*') || b.contains('*') || a.contains('?') || b.contains('?') -> true
        a.startsWith(b) || b.startsWith(a) -> true
        else -> false
    }

    private fun matchSegment(patternSegment: String, part: String): Boolean {
        if (patternSegment == "*") return part.isNotEmpty()
        var p = 0
        var t = 0
        var star = -1
        var mark = 0
        while (t < part.length) {
            when {
                p < patternSegment.length && patternSegment[p] == '*' -> {
                    star = p
                    mark = t
                    p++
                }
                p < patternSegment.length && patternSegment[p] == part[t] -> {
                    p++
                    t++
                }
                star >= 0 -> {
                    p = star + 1
                    mark++
                    t = mark
                }
                else -> return false
            }
        }
        while (p < patternSegment.length && patternSegment[p] == '*') p++
        return p == patternSegment.length
    }

    override fun toString(): String = spec

    override fun equals(other: Any?): Boolean = other is PathPattern && other.spec == spec

    override fun hashCode(): Int = spec.hashCode()
}
