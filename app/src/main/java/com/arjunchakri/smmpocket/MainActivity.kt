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
            settings.allowFileAccess = false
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
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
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
                webView.evaluateJavascript(
                    "window.onSaveFolderSelected && window.onSaveFolderSelected(true)", null
                )
            } catch (e: Exception) {
                val message = JSONObject.quote(e.message ?: "Could not retain folder access.")
                webView.evaluateJavascript(
                    "window.onSaveFolderError && window.onSaveFolderError($message)", null
                )
            }
        }
    }

    inner class PythonBridge {
        @JavascriptInterface
        fun request(action: String, payload: String, requestId: String) {
            worker.execute {
                val response = try {
                    Python.getInstance().getModule("api")
                        .callAttr("dispatch", action, payload).toString()
                } catch (error: Exception) {
                    JSONObject().put("ok", false)
                        .put("error", error.message ?: "Unexpected error").toString()
                }
                runOnUiThread {
                    val id = JSONObject.quote(requestId)
                    val body = JSONObject.quote(response)
                    webView.evaluateJavascript(
                        "window.NativeBridge.resolve(" + id + "," + body + ")", null
                    )
                }
            }
        }

        @JavascriptInterface
        fun chooseSaveFolder() {
            runOnUiThread { chooseEdenFolder() }
        }

        @JavascriptInterface
        fun saveStatus(): String = saveStorage.status().toString()

        @JavascriptInterface
        fun scanSaves(): String = saveStorage.scan().toString()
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
