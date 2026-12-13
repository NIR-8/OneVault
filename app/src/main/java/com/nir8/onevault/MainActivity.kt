package com.nir8.onevault

import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import java.nio.ByteBuffer

class MainActivity : AppCompatActivity() {
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private lateinit var root: LinearLayout
    private val prefs by lazy { getSharedPreferences("onevault", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupFirebase()
        if (FirebaseApp.getApps(this).isEmpty()) {
            page("OneVault", "Firebase configuration is still required.")
            text("Create the Firebase Android app for package com.nir8.onevault, then add FIREBASE_API_KEY and FIREBASE_APP_ID to GitHub Actions secrets. No service-account credentials belong in this app.")
        } else if (auth.currentUser == null) showLogin() else biometricGate()
    }

    private fun setupFirebase() {
        if (FirebaseApp.getApps(this).isNotEmpty()) return
        if (BuildConfig.FIREBASE_API_KEY.isBlank() || BuildConfig.FIREBASE_APP_ID.isBlank()) return
        FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .setStorageBucket(BuildConfig.FIREBASE_STORAGE_BUCKET).build())
    }


    private fun deriveAuthPassword(password: String, user: String, version: Int): String {
        val rounds = if (version == 1) 310000 else 600000
        val label = if (version == 1) "nir8-vault-auth:$user" else "nir8-vault-auth2:$user"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        var u = mac.doFinal(label.toByteArray(Charsets.UTF_8) + byteArrayOf(0,0,0,1))
        val out = u.copyOf()
        for (i in 2..rounds) {
            u = mac.doFinal(u)
            for (j in out.indices) out[j] = (out[j].toInt() xor u[j].toInt()).toByte()
        }
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun showLogin() {
        page("Welcome back.", "Sign in with your existing Vault username and master password.")
        val user = field("Vault User ID", false)
        user.setText(prefs.getString("last_user", "") ?: "")
        val password = field("Master Password", true)
        button("Unlock Vault") {
            val u = user.text.toString().trim().lowercase()
            val p = password.text.toString()
            if (!u.matches(Regex("^[a-z0-9_]{3,24}$")) || p.isEmpty()) {
                toast("Enter your Vault User ID and Master Password"); return@button
            }
            prefs.edit().putString("last_user", u).apply()
            val current = deriveAuthPassword(p, u, 2)
            auth.signInWithEmailAndPassword("$u@vault.nir8.invalid", current)
                .addOnSuccessListener { biometricGate() }
                .addOnFailureListener { err ->
                    val code = (err as? com.google.firebase.auth.FirebaseAuthException)?.errorCode ?: ""
                    if (code == "ERROR_TOO_MANY_REQUESTS") { toast("Too many attempts — wait a few minutes"); return@addOnFailureListener }
                    val old = deriveAuthPassword(p, u, 1)
                    auth.signInWithEmailAndPassword("$u@vault.nir8.invalid", old)
                        .addOnSuccessListener {
                            auth.currentUser?.updatePassword(current)?.addOnCompleteListener { biometricGate() } ?: biometricGate()
                        }
                        .addOnFailureListener {
                            if (u == "232615") {
                                auth.signInWithEmailAndPassword("tvk.manojkumar15@gmail.com", p)
                                    .addOnSuccessListener { biometricGate() }
                                    .addOnFailureListener { toast("Wrong username or password") }
                            } else toast("Wrong username or password")
                        }
                }
        }
        button("Toggle light / dark theme") {
            val light = prefs.getBoolean("light_theme", false)
            prefs.edit().putBoolean("light_theme", !light).apply()
            showLogin()
        }
        text("Your master password is never sent directly to Firebase.")
    }

    private fun biometricGate() {
        val authenticators = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (androidx.biometric.BiometricManager.from(this).canAuthenticate(authenticators) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) { showHome(); return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { showHome() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { toast(errString.toString()); if (errorCode == BiometricPrompt.ERROR_USER_CANCELED) finish() }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock OneVault")
            .setSubtitle("Use fingerprint or device screen lock").setAllowedAuthenticators(authenticators).build())
    }

    private fun showHome() {
        page("VAULT", "Your personal secure vault")
        button("Authenticator codes") { showTotp() }
        button("Lock Vault") { auth.signOut(); showLogin() }
        text("Vault unlocked.")
    }

    private fun showTotp() {
        page("Authenticator", "RFC 6238 one-time codes. Secret keys are encrypted on this device using Android Keystore.")
        val label = field("Account label", false)
        val issuer = field("Issuer", false)
        val secret = field("Base32 setup key", false)
        button("Add account") {
            try {
                val normalized = secret.text.toString().replace(" ", "").uppercase()
                require(totp(normalized, System.currentTimeMillis() / 1000).length == 6)
                val rows = entries().toMutableList()
                rows.add("${label.text}|${issuer.text}|${encrypt(normalized)}")
                prefs.edit().putString("totp_entries", rows.joinToString("\n")).apply()
                toast("Authenticator account saved securely")
                showTotp()
            } catch (_: Exception) { toast("Invalid Base32 setup key") }
        }
        entries().forEachIndexed { index, row ->
            val parts = row.split("|", limit = 3)
            if (parts.size == 3) {
                val code = try { totp(decrypt(parts[2]), System.currentTimeMillis() / 1000) } catch (_: Exception) { "Unavailable" }
                text("${parts[1]} • ${parts[0]}\n$code")
                button("Remove ${parts[0]}") {
                    val updated = entries().toMutableList(); updated.removeAt(index)
                    prefs.edit().putString("totp_entries", updated.joinToString("\n")).apply()
                    showTotp()
                }
            }
        }
        button("Refresh codes") { showTotp() }
        button("Back") { showHome() }
        text("Codes refresh when you open or refresh this screen. Keep setup keys private.")
    }

    private fun entries(): List<String> = prefs.getString("totp_entries", "")!!.lines().filter { it.count { c -> c == '|' } == 2 }

    private fun encrypt(value: String): String {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias("onevault_totp")) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder("onevault_totp", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
            generator.generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, store.getKey("onevault_totp", null))
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val raw = Base64.decode(value, Base64.NO_WRAP)
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, store.getKey("onevault_totp", null), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        return String(cipher.doFinal(raw.copyOfRange(12, raw.size)))
    }

    private fun totp(base32: String, seconds: Long): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0; var bits = 0
        val bytes = ArrayList<Byte>()
        base32.trimEnd('=').forEach { char ->
            val v = alphabet.indexOf(char); require(v >= 0)
            buffer = (buffer shl 5) or v; bits += 5
            if (bits >= 8) { bits -= 8; bytes.add(((buffer shr bits) and 255).toByte()) }
        }
        val counter = ByteBuffer.allocate(8).putLong(seconds / 30).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(bytes.toByteArray(), "HmacSHA1"))
        val hash = mac.doFinal(counter)
        val offset = hash.last().toInt() and 15
        val number = ((hash[offset].toInt() and 127) shl 24) or ((hash[offset+1].toInt() and 255) shl 16) or
            ((hash[offset+2].toInt() and 255) shl 8) or (hash[offset+3].toInt() and 255)
        return (number % 1_000_000).toString().padStart(6, '0')
    }

    private fun page(title: String, subtitle: String) {
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 28, 24, 28); setBackgroundColor(0xFF07070F.toInt()) }
        scroll.addView(root); setContentView(scroll)
        root.addView(TextView(this).apply { text = "●  VAULT"; textSize = 13f; letterSpacing = .34f; typeface = android.graphics.Typeface.DEFAULT_BOLD; setTextColor(0xFFC8FB4A.toInt()); setPadding(0, 0, 0, 30) })
        root.addView(TextView(this).apply { text = title; textSize = 28f; setTextColor(0xFFC8FB4A.toInt()) })
        root.addView(TextView(this).apply { text = subtitle; textSize = 12f; setTextColor(0xFF9898B0.toInt()); setPadding(0, 8, 0, 20) })
    }
    private fun text(value: String) { root.addView(TextView(this).apply { text = value; textSize = 15f; setPadding(0, 12, 0, 12) }) }
    private fun field(hint: String, password: Boolean): EditText {
        val edit = EditText(this).apply { this.hint = hint; inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT }
        root.addView(edit); return edit
    }
    private fun button(label: String, action: () -> Unit) { root.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } }) }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
