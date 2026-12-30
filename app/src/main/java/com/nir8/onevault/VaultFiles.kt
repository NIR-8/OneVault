package com.nir8.onevault

import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/** Backup import and export: a WebView can neither pick nor save files without native help. */
class VaultFiles(private val activity: AppCompatActivity) {
    private var pendingText: String? = null
    private var pendingPick: ValueCallback<Array<Uri>>? = null

    private val saver = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val text = pendingText
        pendingText = null
        if (text == null) return@registerForActivityResult
        val saved = uri != null && try {
            activity.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        } catch (_: Exception) { false }
        Toast.makeText(activity, if (saved) "File saved" else "File was NOT saved", Toast.LENGTH_LONG).show()
    }

    private val picker = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingPick?.onReceiveValue(uri?.let { arrayOf(it) })
        pendingPick = null
    }

    fun attach(webView: WebView) {
        webView.addJavascriptInterface(this, "VaultFiles")
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                pendingPick?.onReceiveValue(null)
                pendingPick = callback
                return try { picker.launch(arrayOf("*/*")); true }
                catch (_: Exception) { pendingPick = null; false }
            }
        }
    }

    /** Route the page's "download a blob" links to save(). Run after the page has loaded. */
    fun hookDownloads(webView: WebView) {
        webView.evaluateJavascript("""
            (function(){
              if (window.__vaultDownloads) return;
              window.__vaultDownloads = true;
              var click = HTMLAnchorElement.prototype.click;
              HTMLAnchorElement.prototype.click = function(){
                if (this.download && this.href.indexOf('blob:') === 0) {
                  var name = this.download;
                  fetch(this.href).then(function(r){ return r.text(); }).then(function(t){ VaultFiles.save(name, t); });
                  return;
                }
                return click.call(this);
              };
            })();
        """.trimIndent(), null)
    }

    @JavascriptInterface
    fun save(name: String, text: String) {
        activity.runOnUiThread {
            pendingText = text
            try { saver.launch(name) }
            catch (_: Exception) {
                pendingText = null
                Toast.makeText(activity, "No app is available to save files", Toast.LENGTH_LONG).show()
            }
        }
    }
}
