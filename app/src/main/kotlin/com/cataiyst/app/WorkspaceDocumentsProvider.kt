package com.cataiyst.app

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.util.Base64
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/**
 * The deliberate mouth through which the user's other apps can reach Cataiyst's private directory.
 * One root and nothing else: `workspace/`, the code, read-write.
 *
 * The root is not the whole `filesDir`, and a document id resolves only inside it: the
 * canonical-prefix check is what stops `..`, and a symlink planted in the workspace, from walking
 * anywhere else. The provider is exported, but only to holders of MANAGE_DOCUMENTS — the system
 * picker and file managers the user has already chosen to let look at their storage.
 */
class WorkspaceDocumentsProvider : DocumentsProvider() {

    private fun workspaceRoot(): File = File(context!!.filesDir, "workspace")

    // docId = "<root>:<base64url(rel)>", rel empty at the root. base64 keeps the id to a single
    // URI path segment, which is what DocumentsContract.getDocumentId reads back.
    private fun docId(rootId: String, rel: String): String =
        "$rootId:" + Base64.encodeToString(rel.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)

    private fun decodeRel(docId: String): String {
        val colon = docId.indexOf(':')
        if (colon < 0) return ""
        return String(Base64.decode(docId.substring(colon + 1), Base64.URL_SAFE), Charsets.UTF_8)
    }

    private fun rootOf(rootId: String): File = when (rootId) {
        ROOT_WORKSPACE -> workspaceRoot()
        else -> throw FileNotFoundException("no such root: $rootId")
    }

    private class Doc(val rootId: String, val rel: String, val file: File, val isRoot: Boolean)

    private fun resolve(documentId: String): Doc {
        val rootId = documentId.substringBefore(':')
        val rel = decodeRel(documentId)
        val base = rootOf(rootId)
        val target = if (rel.isEmpty()) base else File(base, rel)
        val canonical = target.canonicalFile
        val baseCanonical = base.canonicalFile
        if (canonical != baseCanonical && !canonical.path.startsWith(baseCanonical.path + File.separator)) {
            throw FileNotFoundException("refusing path outside its root")
        }
        return Doc(rootId, rel, canonical, canonical == baseCanonical)
    }

    override fun onCreate(): Boolean = true

    // ---- roots ------------------------------------------------------------

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val columns = projection ?: arrayOf(
            DocumentsContract.Root.COLUMN_ROOT_ID,
            DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_TITLE,
            DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_ICON,
        )
        val cursor = MatrixCursor(columns)
        addRoot(cursor, ROOT_WORKSPACE, "Cataiyst 工作区", DocumentsContract.Root.FLAG_LOCAL_ONLY or DocumentsContract.Root.FLAG_SUPPORTS_CREATE)
        return cursor
    }

    private fun addRoot(cursor: MatrixCursor, rootId: String, title: String, flags: Int) {
        val row = cursor.newRow()
        for (column in cursor.columnNames) {
            when (column) {
                DocumentsContract.Root.COLUMN_ROOT_ID -> row.add(rootId)
                DocumentsContract.Root.COLUMN_DOCUMENT_ID -> row.add(docId(rootId, ""))
                DocumentsContract.Root.COLUMN_TITLE -> row.add(title)
                DocumentsContract.Root.COLUMN_FLAGS -> row.add(flags)
                DocumentsContract.Root.COLUMN_ICON -> row.add(0)
                else -> row.add(null)
            }
        }
    }

    // ---- documents --------------------------------------------------------

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val parent = resolve(parentDocumentId)
        val dir = parent.file
        if (!dir.isDirectory) throw FileNotFoundException("not a directory: $parentDocumentId")

        val columns = projection ?: arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )
        val entries = dir.listFiles().orEmpty().sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() },
        )
        val cursor = MatrixCursor(columns)
        for (child in entries) {
            val rel = if (parent.rel.isEmpty()) child.name else "${parent.rel}/${child.name}"
            addEntry(cursor, Doc(parent.rootId, rel, child, isRoot = false))
        }
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val doc = resolve(documentId)
        val columns = projection ?: arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
        )
        val cursor = MatrixCursor(columns)
        addEntry(cursor, doc)
        return cursor
    }

    private fun addEntry(cursor: MatrixCursor, doc: Doc) {
        val file = doc.file
        val isDir = file.isDirectory
        val flags = when {
            isDir -> DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE
            else -> DocumentsContract.Document.FLAG_SUPPORTS_WRITE or
                DocumentsContract.Document.FLAG_SUPPORTS_DELETE or
                DocumentsContract.Document.FLAG_SUPPORTS_RENAME
        }
        val row = cursor.newRow()
        for (column in cursor.columnNames) {
            when (column) {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID -> row.add(docId(doc.rootId, doc.rel))
                DocumentsContract.Document.COLUMN_DISPLAY_NAME -> row.add(file.name)
                DocumentsContract.Document.COLUMN_MIME_TYPE -> row.add(if (isDir) DocumentsContract.Document.MIME_TYPE_DIR else mimeFor(file))
                DocumentsContract.Document.COLUMN_SIZE -> row.add(if (isDir) null else file.length())
                DocumentsContract.Document.COLUMN_LAST_MODIFIED -> row.add(file.lastModified())
                DocumentsContract.Document.COLUMN_FLAGS -> row.add(flags)
                else -> row.add(null)
            }
        }
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val doc = resolve(documentId)
        if (doc.isRoot || doc.file.isDirectory) throw FileNotFoundException("cannot open a directory")
        var access = if (mode.contains("w") && mode.contains("r")) {
            ParcelFileDescriptor.MODE_READ_WRITE
        } else if (mode.contains("w")) {
            ParcelFileDescriptor.MODE_WRITE_ONLY
        } else {
            ParcelFileDescriptor.MODE_READ_ONLY
        }
        if (mode.contains("t")) access = access or ParcelFileDescriptor.MODE_TRUNCATE
        return ParcelFileDescriptor.open(doc.file, access)
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = resolve(parentDocumentId)
        if (!parent.file.isDirectory) throw FileNotFoundException("parent is not a directory")
        val target = File(parent.file, displayName)
        if (target.exists()) throw FileNotFoundException("already exists: $displayName")
        val asDir = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
        val ok = if (asDir) target.mkdirs() else target.createNewFile()
        if (!ok) throw FileNotFoundException("could not create $displayName")
        val rel = if (parent.rel.isEmpty()) displayName else "${parent.rel}/$displayName"
        return docId(parent.rootId, rel)
    }

    override fun deleteDocument(documentId: String) {
        val doc = resolve(documentId)
        if (doc.isRoot) throw FileNotFoundException("cannot delete a root")
        val gone = if (doc.file.isDirectory) doc.file.deleteRecursively() else doc.file.delete()
        if (!gone) throw FileNotFoundException("delete failed")
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val doc = resolve(documentId)
        if (doc.isRoot) throw FileNotFoundException("cannot rename a root")
        val to = File(doc.file.parentFile, displayName)
        if (to.exists()) throw FileNotFoundException("already exists: $displayName")
        if (!doc.file.renameTo(to)) throw FileNotFoundException("rename failed")
        val parentRel = doc.rel.substringBeforeLast('/', missingDelimiterValue = "")
        val newRel = if (parentRel.isEmpty()) displayName else "$parentRel/$displayName"
        return docId(doc.rootId, newRel)
    }

    override fun getDocumentType(documentId: String): String {
        val doc = resolve(documentId)
        return if (doc.file.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else mimeFor(doc.file)
    }

    private fun mimeFor(file: File): String = when (file.extension.lowercase()) {
        "json", "jsonl" -> "application/json"
        "md", "markdown" -> "text/markdown"
        "kt", "kts" -> "text/x-kotlin"
        "txt", "log" -> "text/plain"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
            ?: "application/octet-stream"
    }

    private companion object {
        const val ROOT_WORKSPACE = "workspace"
    }
}
