package com.cataiyst.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File

/**
 * Copies a tree the user picked in SAF into a private workspace.
 *
 * Copy, not mount: the internal workspace is a real directory, and that is what git, the guest
 * shell and the file watcher all need. A `content://` root would trade every one of those for a
 * slower, read-mostly tree; importing once keeps the workspace honest and the features intact.
 *
 * The whole copy is budgeted and reported. A provider that returns an unreadable child is counted
 * as skipped rather than aborting the import; a tree over the budget aborts, because half a repo
 * that looks complete is worse than a clear refusal.
 */
internal object WorkspaceImport {

    const val BUDGET_BYTES = 512L * 1024 * 1024

    sealed interface Outcome {
        data class Done(val files: Int, val dirs: Int, val bytes: Long, val skipped: Int) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    /** The picked folder's own name, for the workspace name when the field was left empty. */
    fun displayName(context: Context, treeUri: Uri): String? = runCatching {
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        context.contentResolver.query(
            documentUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null }
    }.getOrNull()

    fun copyTree(
        context: Context,
        treeUri: Uri,
        target: File,
        budgetBytes: Long = BUDGET_BYTES,
        onFile: () -> Unit = {},
    ): Outcome {
        val resolver = context.contentResolver
        var files = 0
        var dirs = 0
        var bytes = 0L
        var skipped = 0

        fun children(documentId: String): List<Triple<String, String, String>>? = runCatching {
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            resolver.query(
                uri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null, null, null,
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2) ?: ""
                        add(Triple(id, name, mime))
                    }
                }
            }
        }.getOrNull()

        fun sizeOf(documentUri: Uri): Long = runCatching {
            resolver.query(documentUri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)

        /** Null when the directory was copied; a sentence when it was not. */
        fun copyDir(documentId: String, dir: File): String? {
            dir.mkdirs()
            val entries = children(documentId) ?: return "读不到目录「${dir.name}」"
            for ((childId, rawName, mime) in entries) {
                val name = safeName(rawName)
                if (name == null) {
                    skipped++
                    continue
                }
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    dirs++
                    copyDir(childId, File(dir, name))?.let { return it }
                    continue
                }
                val documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                val size = sizeOf(documentUri)
                if (bytes + size > budgetBytes) {
                    return "超过 ${budgetBytes / 1024 / 1024}MB 上限，导入已中止"
                }
                val copied = runCatching {
                    resolver.openInputStream(documentUri)?.use { input ->
                        File(dir, name).outputStream().use { output -> input.copyTo(output) }
                    } != null
                }.getOrDefault(false)
                if (!copied) {
                    skipped++
                    continue
                }
                files++
                bytes += size
                onFile()
            }
            return null
        }

        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val failure = copyDir(rootId, target)
        return if (failure != null) {
            target.deleteRecursively()
            Outcome.Failed(failure)
        } else {
            Outcome.Done(files, dirs, bytes, skipped)
        }
    }

    /** Provider display names are not paths; reject what would leave the target anyway. */
    private fun safeName(raw: String): String? {
        val cleaned = raw.trim().replace('/', '-').replace('\\', '-')
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return null
        return cleaned
    }
}