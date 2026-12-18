package ca.inventorytracker.reports

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

data class StoredFile(val uriString: String, val sizeBytes: Long, val displayName: String)

/**
 * File storage for reports and backups.
 *
 * Preferred destination: the folder the user picked with the Storage Access
 * Framework (persisted tree URI), organised as
 *   InventoryTracker/Master/... and InventoryTracker/Monthly/<year>/...
 * Fallback (no folder picked yet): the app-private "reports" directory,
 * shared through FileProvider. Presence of every stored file can be verified
 * with [exists] — the archive never claims a file exists without checking.
 */
class StorageHelper(private val context: Context) {

    companion object {
        const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        const val MIME_PDF = "application/pdf"
        const val MIME_JSON = "application/json"
    }

    /** Take/refresh the persisted read-write permission for a picked tree. */
    fun persistTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }
    }

    fun writeToTree(
        treeUriString: String, dirSegments: List<String>, fileName: String,
        mime: String, bytes: ByteArray
    ): StoredFile {
        val treeUri = Uri.parse(treeUriString)
        var parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        for (segment in dirSegments) {
            parentDocId = findOrCreateDir(treeUri, parentDocId, segment)
        }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        // Overwrite: delete an existing file with the same name first.
        findChild(treeUri, parentDocId, fileName)?.let { existingId ->
            val existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId)
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, existingUri) }
        }
        val docUri = DocumentsContract.createDocument(context.contentResolver, parentUri, mime, fileName)
            ?: throw IllegalStateException("Could not create $fileName in the selected folder")
        context.contentResolver.openOutputStream(docUri, "w")?.use { it.write(bytes) }
            ?: throw IllegalStateException("Could not open $fileName for writing")
        return StoredFile(docUri.toString(), bytes.size.toLong(), fileName)
    }

    fun writeToAppStorage(subDir: String, fileName: String, bytes: ByteArray): StoredFile {
        val dir = File(context.filesDir, "reports/$subDir").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(bytes)
        return StoredFile(Uri.fromFile(file).toString(), file.length(), fileName)
    }

    fun exists(uriString: String): Boolean = try {
        val uri = Uri.parse(uriString)
        when (uri.scheme) {
            "file" -> File(uri.path ?: "").exists()
            "content" -> context.contentResolver.query(uri, null, null, null, null)?.use { it.moveToFirst() } ?: false
            else -> false
        }
    } catch (e: Exception) { false }

    fun size(uriString: String): Long = try {
        val uri = Uri.parse(uriString)
        when (uri.scheme) {
            "file" -> File(uri.path ?: "").length()
            "content" -> queryColumn(uri, DocumentsContract.Document.COLUMN_SIZE)?.toLong() ?: 0L
            else -> 0L
        }
    } catch (e: Exception) { 0L }

    fun readBytes(uriString: String): ByteArray {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file") File(uri.path ?: "").readBytes()
        else context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read $uriString")
    }

    private fun queryColumn(uri: Uri, column: String): String? =
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun findOrCreateDir(treeUri: Uri, parentDocId: String, name: String): String {
        findChild(treeUri, parentDocId, name, DocumentsContract.Document.MIME_TYPE_DIR)?.let { return it }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = DocumentsContract.createDocument(
            context.contentResolver, parentUri, DocumentsContract.Document.MIME_TYPE_DIR, name
        ) ?: throw IllegalStateException("Could not create folder $name")
        return DocumentsContract.getDocumentId(created)
    }

    private fun findChild(treeUri: Uri, parentDocId: String, name: String, mime: String? = null): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ), null, null, null
            )
            while (cursor?.moveToNext() == true) {
                val display = cursor.getString(1)
                val type = cursor.getString(2)
                if (display == name && (mime == null || type == mime)) return cursor.getString(0)
            }
        } finally {
            cursor?.close()
        }
        return null
    }
}
