package com.cataiyst.app

/** One row of `git log`, as the repo panel shows it. */
data class GitCommit(val hash: String, val author: String, val whenText: String, val subject: String)

/**
 * Parses `git log --pretty=format:'%h%x1f%an%x1f%ar%x1f%s'`.
 *
 * A unit separator rather than a comma because a commit subject is arbitrary text: an author who
 * writes "fix: a, b" must not become three fields. A line without all four fields is dropped rather
 * than shown half-parsed.
 */
object GitLog {

    private const val SEPARATOR = '\u001f'

    fun parse(output: String, limit: Int = 30): List<GitCommit> =
        output.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split(SEPARATOR)
                if (parts.size < 4) {
                    null
                } else {
                    GitCommit(
                        hash = parts[0].trim(),
                        author = parts[1].trim(),
                        whenText = parts[2].trim(),
                        // Everything after the third separator is the subject, separators included.
                        subject = parts.subList(3, parts.size).joinToString(SEPARATOR.toString()),
                    )
                }
            }
            .take(limit)
            .toList()
}