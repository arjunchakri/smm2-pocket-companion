package com.arjunchakri.smmpocket

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Eden save access via the Storage Access Framework. All writes are preceded by an
 * app-private backup. No broad filesystem permission is requested.
 */
class SaveStorage(private val context: Context) {
    private val prefs = context.getSharedPreferences("save_storage", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private val backupsDir = File(context.filesDir, "save-backups").apply { mkdirs() }

    private data class SaveLocation(val id: String, val path: String)
    private data class Doc(val id: String, val name: String, val directory: Boolean)

    fun rememberTree(uri: Uri, flags: Int) {
        val grants = flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        resolver.takePersistableUriPermission(uri, grants)
        prefs.edit().putString("tree_uri", uri.toString()).apply()
    }

    fun savedTree(): Uri? = prefs.getString("tree_uri", null)?.let(Uri::parse)

    fun status(): JSONObject {
        val uri = savedTree()
        return JSONObject().put("selected", uri != null).put("uri", uri?.toString() ?: JSONObject.NULL)
    }

    private fun children(tree: Uri, parentId: String): List<Doc> {
        val result = mutableListOf<Doc>()
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        resolver.query(uri, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        ), null, null, null)?.use { c ->
            while (c.moveToNext()) result += Doc(
                c.getString(0), c.getString(1) ?: "",
                c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
            )
        } ?: throw IOException("Could not read this folder. Reconnect the Eden folder.")
        return result
    }

    private fun findSave(tree: Uri): Pair<SaveLocation, Int> {
        val root = DocumentsContract.getTreeDocumentId(tree)
        data class Node(val id: String, val path: String, val depth: Int)
        val queue = ArrayDeque<Node>()
        queue.add(Node(root, "", 0))
        var visited = 0
        while (queue.isNotEmpty() && visited < 5000) {
            val node = queue.removeFirst()
            visited++
            val dirs = runCatching { children(tree, node.id) }.getOrDefault(emptyList())
            for (entry in dirs) {
                if (!entry.directory) continue
                val path = if (node.path.isEmpty()) entry.name else "${node.path}/${entry.name}"
                if (entry.name.equals("01009B90006DC000", true)) {
                    val inside = children(tree, entry.id)
                    val modern = inside.firstOrNull { it.directory && it.name == "0" }
                    val target = modern ?: entry
                    return SaveLocation(target.id, if (modern != null) "$path/0" else path) to visited
                }
                if (node.depth < 9 && entry.name.lowercase() !in setOf("cache", "shader", "log", "logs")) {
                    queue.add(Node(entry.id, path, node.depth + 1))
                }
            }
        }
        throw IOException(if (visited >= 5000) "Search limit reached. Select the nand or save folder directly." else
            "SMM2 save folder not found. Open SMM2 in Eden once, close Eden, then reconnect the Eden folder.")
    }

    fun scan(): JSONObject {
        return try {
            val tree = savedTree() ?: throw IOException("Choose your Eden folder first.")
            val (location, visited) = findSave(tree)
            val files = children(tree, location.id).filter { !it.directory }
            val dataSlots = files.mapNotNull { Regex("course_data_(\\d{3})\\.bcd").matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull() }.toSet()
            val thumbSlots = files.mapNotNull { Regex("course_thumb_(\\d{3})\\.btl").matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull() }.toSet()
            val slots = JSONArray()
            for (slot in 0 until 180) {
                slots.put(JSONObject().put("slot", slot)
                    .put("category", if (slot < 120) "My Courses" else "Downloaded Courses")
                    .put("hasCourse", slot in dataSlots).put("hasThumbnail", slot in thumbSlots))
            }
            JSONObject().put("ok", true).put("titleFolderFound", true)
                .put("savePath", location.path).put("documentsScanned", visited)
                .put("courseCount", dataSlots.size).put("thumbnailCount", thumbSlots.size)
                .put("slots", slots).put("message", "SMM2 save found · ${dataSlots.size}/180 course slots detected.")
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", e.message ?: "Save scan failed.")
        }
    }

    private fun readDoc(tree: Uri, docId: String): ByteArray =
        resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, docId))?.use { it.readBytes() }
            ?: throw IOException("Could not read save file.")

    private fun writeDoc(tree: Uri, parentId: String, name: String, bytes: ByteArray) {
        val existing = children(tree, parentId).firstOrNull { !it.directory && it.name == name }
        val uri = existing?.let { DocumentsContract.buildDocumentUriUsingTree(tree, it.id) }
            ?: DocumentsContract.createDocument(
                resolver, DocumentsContract.buildDocumentUriUsingTree(tree, parentId),
                "application/octet-stream", name
            ) ?: throw IOException("Could not create $name.")
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IOException("Could not write $name.")
        val verify = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Could not verify $name.")
        if (!verify.contentEquals(bytes)) throw IOException("Write verification failed for $name.")
    }

    private fun makeBackup(tree: Uri, location: SaveLocation, slot: Int): File? {
        val dataName = "course_data_%03d.bcd".format(slot)
        val thumbName = "course_thumb_%03d.btl".format(slot)
        val docs = children(tree, location.id).filter { !it.directory && (it.name == dataName || it.name == thumbName) }
        if (docs.isEmpty()) return null
        val file = File(backupsDir, "slot-${slot}-${System.currentTimeMillis()}.zip")
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            docs.forEach { doc ->
                zip.putNextEntry(ZipEntry(doc.name))
                zip.write(readDoc(tree, doc.id))
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("backup-info.txt"))
            zip.write("SMM2 Pocket Companion slot $slot backup".toByteArray())
            zip.closeEntry()
        }
        return file
    }

    /** Writes an already-encrypted Nintendo course file into a slot, backing up old files first. */
    @Synchronized
    fun injectCourse(slot: Int, courseData: ByteArray): JSONObject {
        require(slot in 0 until 180) { "Slot must be between 0 and 179." }
        require(courseData.size == 376832 && String(courseData, 12, 4, Charsets.US_ASCII) == "SCDL") {
            "The downloaded file is not a valid SMM2 course file."
        }
        val tree = savedTree() ?: throw IOException("Choose your Eden folder first.")
        val location = findSave(tree).first
        val backup = makeBackup(tree, location, slot)
        val name = "course_data_%03d.bcd".format(slot)
        writeDoc(tree, location.id, name, courseData)
        return JSONObject().put("ok", true).put("slot", slot).put("backupCreated", backup != null)
            .put("backupName", backup?.name ?: JSONObject.NULL)
            .put("message", "Course data written and verified in slot $slot. Existing slot data was backed up when present.")
    }

    fun listBackups(): JSONObject {
        val items = JSONArray()
        backupsDir.listFiles()?.filter { it.isFile && it.extension == "zip" }?.sortedByDescending { it.lastModified() }?.forEach {
            items.put(JSONObject().put("name", it.name).put("size", it.length()).put("modified", it.lastModified()))
        }
        return JSONObject().put("backups", items)
    }

    @Synchronized
    fun restoreLatestBackup(): JSONObject {
        val backup = backupsDir.listFiles()?.filter { it.isFile && it.extension == "zip" }?.maxByOrNull { it.lastModified() }
            ?: throw IOException("No app backup is available yet.")
        val tree = savedTree() ?: throw IOException("Choose your Eden folder first.")
        val location = findSave(tree).first
        var restored = 0
        ZipInputStream(backup.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && (entry.name.matches(Regex("course_(data|thumb)_\\d{3}\\.(bcd|btl)")))) {
                    writeDoc(tree, location.id, entry.name, zip.readBytes())
                    restored++
                }
                zip.closeEntry()
            }
        }
        return JSONObject().put("ok", true).put("restoredFiles", restored)
            .put("backupName", backup.name).put("message", "Restored $restored file(s) from ${backup.name}.")
    }
}
