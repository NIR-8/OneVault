package com.nir8.onevault

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.ViewCompat
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep Android system bars visible and keep WebView content inside their safe area.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.rgb(7, 7, 15)
        window.navigationBarColor = android.graphics.Color.rgb(7, 7, 15)
        WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        webView = WebView(this)
        webView.setBackgroundColor(android.graphics.Color.rgb(7, 7, 15))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(VaultBridge(), "VaultNative")
        webView.clipToPadding = true
        ViewCompat.setOnApplyWindowInsetsListener(webView) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        val appInfo = packageManager.getPackageInfo(packageName, 0)
        val frame = android.widget.FrameLayout(this)
        frame.addView(webView, android.widget.FrameLayout.LayoutParams(-1, -1))
        val versionLabel = android.widget.TextView(this).apply {
            text = "OneVault ${appInfo.versionName}  •  Released 16 Dec 2026"
            textSize = 10f; setTextColor(android.graphics.Color.LTGRAY); gravity = android.view.Gravity.CENTER
            setPadding(10, 5, 10, 5); alpha = 0.78f; isClickable = false
        }
        frame.addView(versionLabel, android.widget.FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 6 })
        setContentView(frame)
        ViewCompat.requestApplyInsets(webView)
        val html = assets.open("vault.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .replace("__FIREBASE_API_KEY__", BuildConfig.FIREBASE_API_KEY)
        webView.loadDataWithBaseURL("https://vault.nir8.invalid/", html, "text/html", "UTF-8", null)
    }


    private inner class VaultBridge {
        private val prefs get() = getSharedPreferences("vault_biometric", MODE_PRIVATE)
        private val alias = "onevault_biometric_key_v1"
        @JavascriptInterface fun hasCredential(): Boolean =
            prefs.contains("user") && prefs.contains("cipher") && prefs.contains("iv")
        @JavascriptInterface fun clearCredential() {
            prefs.edit().clear().apply()
            try { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) } } catch (_: Exception) { }
        }
        @JavascriptInterface fun saveCredential(user: String, password: String) {
            runOnUiThread {
                try {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, biometricKey())
                    val prompt = biometricPrompt(
                        "Enable fingerprint unlock",
                        "Confirm your fingerprint to protect this Vault login",
                        { result ->
                            try {
                                val encrypted = result.cryptoObject?.cipher?.doFinal(password.toByteArray(Charsets.UTF_8))
                                    ?: throw IllegalStateException("Biometric encryption unavailable")
                                prefs.edit().putString("user", user)
                                    .putString("cipher", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                                    .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).apply()
                                webView.evaluateJavascript("window.__vaultCredentialSaved && window.__vaultCredentialSaved(true)", null)
                            } catch (e: Exception) {
                                webView.evaluateJavascript("window.__vaultCredentialSaved && window.__vaultCredentialSaved(false)", null)
                            }
                        },
                        { clearCredential(); webView.evaluateJavascript("window.__vaultCredentialSaved && window.__vaultCredentialSaved(false)", null) }
                    )
                    prompt.authenticate(promptInfo("Enable fingerprint unlock"), BiometricPrompt.CryptoObject(cipher))
                } catch (e: Exception) {
                    clearCredential()
                    webView.evaluateJavascript("window.__vaultCredentialSaved && window.__vaultCredentialSaved(false)", null)
                }
            }
        }
        @JavascriptInterface fun biometricUnlock() {
            runOnUiThread {
                try {
                    val iv = Base64.decode(prefs.getString("iv", "") ?: "", Base64.NO_WRAP)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, biometricKey(), GCMParameterSpec(128, iv))
                    val prompt = biometricPrompt(
                        "Unlock OneVault",
                        "Use your fingerprint to unlock your Vault",
                        { result ->
                            try {
                                val plain = result.cryptoObject?.cipher?.doFinal(
                                    Base64.decode(prefs.getString("cipher", "") ?: "", Base64.NO_WRAP)
                                ) ?: throw IllegalStateException("Biometric decryption unavailable")
                                val user = prefs.getString("user", "") ?: ""
                                val password = String(plain, Charsets.UTF_8)
                                val payload = JSONObject().put("user", user).put("password", password)
                                webView.evaluateJavascript("window.__vaultBiometricUnlock && window.__vaultBiometricUnlock(" + JSONObject.quote(payload.toString()) + ")", null)
                            } catch (e: Exception) {
                                webView.evaluateJavascript("window.__vaultBiometricError && window.__vaultBiometricError()", null)
                            }
                        },
                        { webView.evaluateJavascript("window.__vaultBiometricError && window.__vaultBiometricError()", null) }
                    )
                    prompt.authenticate(promptInfo("Unlock OneVault"), BiometricPrompt.CryptoObject(cipher))
                } catch (e: Exception) {
                    clearCredential()
                    webView.evaluateJavascript("window.__vaultBiometricError && window.__vaultBiometricError()", null)
                }
            }
        }
        private fun promptInfo(title: String) = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title).setSubtitle("Biometric authentication required")
            .setNegativeButtonText("Cancel").build()
        private fun biometricPrompt(title: String, subtitle: String,
            success: (BiometricPrompt.AuthenticationResult) -> Unit,
            failure: () -> Unit) = BiometricPrompt(this@MainActivity, ContextCompat.getMainExecutor(this@MainActivity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { success(result) }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { failure() }
                override fun onAuthenticationFailed() { }
            })
        private fun biometricKey(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey)?.let { return it }
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(true)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }
            gen.init(builder.build())
            return gen.generateKey()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
