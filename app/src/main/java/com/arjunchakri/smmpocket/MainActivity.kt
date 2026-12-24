package com.arjunchakri.smmpocket

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private val worker = Executors.newSingleThreadExecutor()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
