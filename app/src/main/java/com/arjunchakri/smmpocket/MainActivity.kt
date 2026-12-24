package com.arjunchakri.smmpocket

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var saveStorage: SaveStorage
    private val worker = Executors.newSingleThreadExecutor()
    private val folderPickerRequest = 4102

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        saveStorage = SaveStorage(this)
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true // Required for the bundled, read-only app assets.
            settings.allowContentAccess = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(PythonBridge(), "Android")
        }
        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun chooseEdenFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, folderPickerRequest)
    }

    @Deprecated("Uses the platform document-tree picker for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != folderPickerRequest) return
        if (resultCode == RESULT_OK && data?.data != null) {
            try {
                saveStorage.rememberTree(data.data!!, data.flags)
                webView.evaluateJavascript("window.onSaveFolderSelected && window.onSaveFolderSelected(true)", null)
            } catch (e: Exception) {
                val message = JSONObject.quote(e.message ?: "Could not retain folder access.")
                webView.evaluateJavascript("window.onSaveFolderError && window.onSaveFolderError($message)", null)
            }
        }
    }

    private fun getBytesWithRetry(url: String): ByteArray {
        var lastError: Exception? = null
        for (attempt in 0..2) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.setRequestProperty("User-Agent", "curl/8.7.1")
            try {
                val status = connection.responseCode
                if (status == HttpURLConnection.HTTP_OK) {
                    val bytes = connection.inputStream.use { it.readBytes() }
                    if (bytes.size == 376832 && String(bytes, 12, 4, Charsets.US_ASCII) == "SCDL") return bytes
                    throw java.io.IOException("The course server returned data in an unexpected format.")
                }
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                lastError = java.io.IOException("HTTP $status. ${detail.take(140)}")
                if (status !in listOf(502, 503, 504, 429)) break
            } catch (e: Exception) {
                lastError = e
            } finally {
                connection.disconnect()
            }
            if (attempt < 2) Thread.sleep(900L * (attempt + 1))
        }
        throw java.io.IOException(lastError?.message ?: "Course server is temporarily unavailable.")
    }

    private fun fetchCourseFile(codeInput: String): ByteArray {
        val code = codeInput.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        require(code.length == 9) { "Enter a valid 9-character course ID." }
        val normalized = code.lowercase()
        try {
            return getBytesWithRetry("https://tgrcode.com/mm2/level_data/$normalized")
        } catch (directError: Exception) {
            try {
                val metaConnection = URL("https://tgrcode.com/mm2/level_info/$normalized").openConnection() as HttpURLConnection
                metaConnection.connectTimeout = 15000
                metaConnection.readTimeout = 20000
                metaConnection.setRequestProperty("User-Agent", "curl/8.7.1")
                val metadata = try {
                    if (metaConnection.responseCode != HttpURLConnection.HTTP_OK) throw java.io.IOException("Course metadata unavailable.")
                    JSONObject(metaConnection.inputStream.bufferedReader().use { it.readText() })
                } finally { metaConnection.disconnect() }
                val dataId = metadata.optLong("data_id", 0L)
                if (dataId > 0L) return getBytesWithRetry("https://tgrcode.com/mm2/level_data_dataid/$dataId")
            } catch (_: Exception) { }
            throw java.io.IOException("TGRCode could not provide this course file. The API may be temporarily unavailable. Original error: ${directError.message}")
        }
    }

    inner class PythonBridge {
        @JavascriptInterface
        fun request(action: String, payload: String, requestId: String) {
            worker.execute {
                val response = try {
                    Python.getInstance().getModule("api").callAttr("dispatch", action, payload).toString()
                } catch (error: Exception) {
                    JSONObject().put("ok", false).put("error", error.message ?: "Unexpected error").toString()
                }
                runOnUiThread {
                    webView.evaluateJavascript(
                        "window.NativeBridge.resolve(" + JSONObject.quote(requestId) + "," +
                            JSONObject.quote(response) + ")", null
                    )
                }
            }
        }

        @JavascriptInterface
        fun chooseSaveFolder() { runOnUiThread { chooseEdenFolder() } }

        @JavascriptInterface
        fun saveStatus(): String = saveStorage.status().toString()

        @JavascriptInterface
        fun scanSaves(): String = saveStorage.scan().toString()

        @JavascriptInterface
        fun listBackups(): String = saveStorage.listBackups().toString()

        @JavascriptInterface
        fun restoreLatestBackup(requestId: String) {
            worker.execute {
                val response = try { saveStorage.restoreLatestBackup().toString() }
                catch (e: Exception) { JSONObject().put("ok", false).put("error", e.message ?: "Restore failed.").toString() }
                runOnUiThread {
                    webView.evaluateJavascript("window.SaveBridge.resolve(" + JSONObject.quote(requestId) + "," +
                        JSONObject.quote(response) + ")", null)
                }
            }
        }

        @JavascriptInterface
        fun downloadAndInjectCourse(courseId: String, slot: Int, requestId: String) {
            worker.execute {
                val response = try {
                    val bytes = fetchCourseFile(courseId)
                    saveStorage.injectCourse(slot, bytes).toString()
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Course injection failed.").toString()
                }
                runOnUiThread {
                    webView.evaluateJavascript("window.SaveBridge.resolve(" + JSONObject.quote(requestId) + "," +
                        JSONObject.quote(response) + ")", null)
                }
            }
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("Android")
            webView.destroy()
        }
        super.onDestroy()
    }
}
