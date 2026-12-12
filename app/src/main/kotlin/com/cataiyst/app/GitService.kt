package com.cataiyst.app

import android.content.Context
import com.cataiyst.app.core.GitEntry
import com.cataiyst.app.core.GitStatus
import java.io.File

/**
 * Git through the one-shot guest.
 *
 * Every call is one `git` invocation inside the project directory — the same place the terminal
 * runs, so the repo the page shows and the repo a command edits are the same one. Paths handed in
 * come from [GitStatus] parsing, not from a text field, and still go through [shQuote].
 */
internal class GitService(private val context: Context, val root: File) {

    data class Snapshot(
        val isRepo: Boolean,
        val entries: List<GitEntry>,
        val branch: String,
        val commits: List<GitCommit>,
        val output: String,
    )

    private val caller = "git:${root.absolutePath}"

    suspend fun snapshot(): Snapshot {
        val inside = exec("git rev-parse --is-inside-work-tree", 20)
        if (inside.output.trim().lineSequence().lastOrNull()?.trim() != "true") {
            return Snapshot(false, emptyList(), "", emptyList(), inside.output)
        }
        val status = exec("git status --porcelain=v1", 25)
        // Unit separators: a subject can contain any punctuation a human types, including commas.
        // `--abbrev-ref HEAD` answers "HEAD" on an unborn branch (init, no first commit). A name
        // that says nothing is worse than the page saying "尚无提交" itself.
        val branch = exec("git rev-parse --abbrev-ref HEAD 2>/dev/null", 20)
            .output.trim().lineSequence().lastOrNull().orEmpty()
            .takeUnless { it == "HEAD" }
            .orEmpty()
        val log = exec("git log --pretty=format:'%h%x1f%an%x1f%ar%x1f%s' -n 30 2>/dev/null", 25)
        return Snapshot(
            isRepo = true,
            entries = GitStatus.parse(status.output),
            branch = branch,
            commits = GitLog.parse(log.output),
            output = status.output,
        )
    }

    /** The whole patch for one commit, capped by the guest's own output limit. */
    suspend fun showCommit(hash: String): String {
        if (hash.isBlank() || hash.any { !it.isLetterOrDigit() }) return ""
        return exec("git show --stat --patch " + hash + " 2>/dev/null", 30).output
    }

    suspend fun diff(path: String): String {
        val worktree = exec("git diff -- " + shQuote(path), 30).output
        if (worktree.isNotBlank()) return worktree
        val cached = exec("git diff --cached -- " + shQuote(path), 30).output
        if (cached.isNotBlank()) return cached
        // An untracked file has no index entry, so both diffs are empty. Comparing against
        // /dev/null is what `git add -N` would stage toward and gives the row something to show.
        return exec("git diff --no-index -- /dev/null " + shQuote(path) + " 2>/dev/null", 30).output
    }

    suspend fun stage(path: String) = exec("git add -- " + shQuote(path), 25)
    suspend fun unstage(path: String) = exec("git restore --staged -- " + shQuote(path), 25)
    suspend fun stageAll() = exec("git add -A", 45)
    suspend fun unstageAll() = exec("git reset -q", 45)
    suspend fun commit(message: String) = exec("git commit -m " + shQuote(message), 45)
    /**
     * A fresh repo needs an identity before its first commit, and the guest has no global one.
     * Setting it locally (not `--global`) keeps the choice inside this project; a user with their
     * own config in an existing repo is never overwritten because init only runs on an empty one.
     */
    suspend fun init() = exec(
        "git init && git config user.email 'cataiyst@local' && git config user.name 'Cataiyst'",
        30,
    )

    private suspend fun exec(script: String, secs: Int): Probe = GuestExec.run(context, caller, root, script, secs)

    private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}