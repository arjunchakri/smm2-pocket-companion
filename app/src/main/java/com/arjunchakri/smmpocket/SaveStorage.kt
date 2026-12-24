package com.arjunchakri.smmpocket

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject

/**
 * Read-only Eden save discovery through Android's Storage Access Framework.
 * No broad storage permission is requested.
 */
class SaveStorage(private val context: Context) {
    private val prefs = context.getSharedPreferences("save_storage", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    fun rememberTree(uri: Uri, flags: Int) {
        val grants = flags and (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        resolver.takePersistableUriPermission(uri, grants)
        prefs.edit().putString("tree_uri", uri.toString()).apply()
    }

    fun savedTree(): Uri? = prefs.getString("tree_uri", null)?.let(Uri::parse)

    fun status(): JSONObject {
        val uri = savedTree()
        return JSONObject().put("selected", uri != null)
            .put("uri", uri?.toString() ?: JSONObject.NULL)
    }

    fun scan(): JSONObject {
        val tree = savedTree() ?: return JSONObject()
            .put("ok", false).put("error", "Choose your Eden folder first.")
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        val matches = JSONArray()
        var visited = 0
        var foundTitle = false
        val queue = ArrayDeque<Pair<Uri, String>>()
        queue.add(root to "")
        while (queue.isNotEmpty() && visited < 5000 && matches.length() < 4) {
            val (parent, relative) = queue.removeFirst()
            val children = try {
                resolver.query(
                    DocumentsContract.buildChildDocumentsUriUsingTree(
                        tree, DocumentsContract.getDocumentId(parent)
                    ),
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    ), null, null, null
                )
            } catch (_: Exception) { null } ?: continue

            children.use { cursor ->
                while (cursor.moveToNext() && visited < 5000) {
                    visited++
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    val child = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    val path = if (relative.isEmpty()) name else "$relative/$name"
                    if (name == "01009B90006DC000") {
                        foundTitle = true
                        val slotFiles = JSONArray()
                        val sub = try {
                            resolver.query(
                                DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
                                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                    DocumentsContract.Document.COLUMN_MIME_TYPE),
                                null, null, null
                            )
                        } catch (_: Exception) { null }
                        sub?.use { c ->
                            while (c.moveToNext()) {
                                val file = c.getString(0) ?: continue
                                if (file.matches(Regex("course_(data|thumb)_\\d{3}\\.(bcd|btl)"))) {
                                    slotFiles.put(file)
                                }
                            }
                        }
                        matches.put(JSONObject().put("path", path)
                            .put("courseFiles", slotFiles.length()).put("files", slotFiles))
                    } else if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        queue.add(child to path)
                    }
                }
            }
        }
        return JSONObject().put("ok", true).put("titleFolderFound", foundTitle)
            .put("saveFolders", matches).put("documentsScanned", visited)
            .put("scanLimitReached", visited >= 5000)
            .put("message", if (foundTitle) "SMM2 save folder found. Read-only scan complete."
                else "No SMM2 save folder found. Open SMM2 in Eden once, close Eden, then scan again.")
    }
}
