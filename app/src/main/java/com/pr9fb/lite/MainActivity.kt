package com.pr9fb.lite

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnEnterCookie: TextView
    private lateinit var btnClearData: TextView
    private lateinit var btnProxy: TextView
    private lateinit var btnReload: TextView
    private lateinit var etUrl: EditText
    private lateinit var btnGo: TextView
    private lateinit var prefs: SharedPreferences

    private var proxyActive = false
    private var proxyUser = ""
    private var proxyPass = ""

    companion object {
        // Android 14 Phone Mode User-Agent
        private const val PHONE_UA =
            "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.6613.127 Mobile Safari/537.36"
        private const val TARGET_URL = "https://m.facebook.com/pages"
        private val FRENCH_HEADERS = mapOf("Accept-Language" to "fr-FR,fr;q=0.9")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("pr9fb_prefs", Context.MODE_PRIVATE)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        btnEnterCookie = findViewById(R.id.btnEnterCookie)
        btnClearData = findViewById(R.id.btnClearData)
        btnProxy = findViewById(R.id.btnProxy)
        btnReload = findViewById(R.id.btnReload)
        etUrl = findViewById(R.id.etUrl)
        btnGo = findViewById(R.id.btnGo)

        setupLiteWebView()
        setupListeners()
        restoreSavedProxyIfEnabled()
        enforceFrenchLocaleCookie()

        loadUrlFrench(TARGET_URL)
    }

    private fun enforceFrenchLocaleCookie() {
        val cm = CookieManager.getInstance()
        val frCookie = "locale=fr_FR; Domain=.facebook.com; Path=/; Secure"
        cm.setCookie("https://m.facebook.com", frCookie)
        cm.setCookie("https://www.facebook.com", frCookie)
        cm.flush()
    }

    private fun loadUrlFrench(url: String) {
        etUrl.setText(url)
        webView.loadUrl(url, FRENCH_HEADERS)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupLiteWebView() {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            userAgentString = PHONE_UA
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setGeolocationEnabled(false)
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
            loadsImagesAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress < 100) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank() && !etUrl.hasFocus()) {
                    etUrl.setText(url)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank() && !etUrl.hasFocus()) {
                    etUrl.setText(url)
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView?,
                handler: HttpAuthHandler?,
                host: String?,
                realm: String?
            ) {
                if (proxyActive && proxyUser.isNotEmpty()) {
                    handler?.proceed(proxyUser, proxyPass)
                } else {
                    super.onReceivedHttpAuthRequest(view, handler, host, realm)
                }
            }
        }
    }

    private fun setupListeners() {
        btnEnterCookie.setOnClickListener {
            showCookieDialog()
        }

        btnClearData.setOnClickListener {
            clearAllBrowserData()
        }

        btnProxy.setOnClickListener {
            showProxyDialog()
        }

        btnReload.setOnClickListener {
            val current = webView.url
            if (current.isNullOrBlank() || current == "about:blank") {
                loadUrlFrench(TARGET_URL)
            } else {
                webView.reload()
            }
        }

        btnGo.setOnClickListener {
            navigateFromSearchBar()
        }

        etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                navigateFromSearchBar()
                true
            } else {
                false
            }
        }
    }

    private fun navigateFromSearchBar() {
        val raw = etUrl.text.toString().trim()
        if (raw.isEmpty()) return

        hideKeyboard()
        etUrl.clearFocus()

        val target = when {
            raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
            raw.contains(".") && !raw.contains(" ") -> "https://$raw"
            else -> "https://www.google.com/search?hl=fr&q=${android.net.Uri.encode(raw)}"
        }
        loadUrlFrench(target)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etUrl.windowToken, 0)
    }

    // ==========================================
    // ENTER COOKIE & INJECT -> m.facebook.com/pages (STRICT FRENCH)
    // ==========================================
    private fun showCookieDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_cookie, null)
        val etCookie = view.findViewById<EditText>(R.id.etCookieInput)
        val btnPaste = view.findViewById<TextView>(R.id.btnPasteCookie)
        val btnInject = view.findViewById<TextView>(R.id.btnInjectAndGo)

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnPaste.setOnClickListener {
            val clip = getClipboardText()
            if (clip.isNotBlank()) {
                etCookie.setText(clip.trim())
                etCookie.setSelection(etCookie.text.length)
            } else {
                toast("Clipboard empty")
            }
        }

        btnInject.setOnClickListener {
            val raw = etCookie.text.toString().trim()
            if (raw.isEmpty()) {
                toast("Paste cookie first!")
                return@setOnClickListener
            }
            dialog.dismiss()
            injectCookiesAndGo(raw)
        }

        dialog.show()
    }

    private fun injectCookiesAndGo(rawCookieStr: String) {
        val cleaned = rawCookieStr
            .removePrefix("Cookie:")
            .removePrefix("cookie:")
            .replace("\n", "")
            .replace("\r", "")
            .trim()

        val cm = CookieManager.getInstance()
        cm.removeAllCookies {
            val domains = listOf(
                "https://m.facebook.com",
                "https://www.facebook.com"
            )

            var count = 0
            for (pair in cleaned.split(";")) {
                val trimmed = pair.trim()
                val idx = trimmed.indexOf('=')
                if (idx <= 0) continue
                val key = trimmed.substring(0, idx).trim()
                val value = trimmed.substring(idx + 1).trim()
                if (key.isEmpty()) continue

                // Skip any non-French locale from pasted cookie; we force fr_FR below
                if (key.equals("locale", ignoreCase = true)) continue

                val cookieHeader = "$key=$value; Domain=.facebook.com; Path=/; Secure"
                for (url in domains) {
                    cm.setCookie(url, cookieHeader)
                }
                count++
            }

            // Force French language cookie
            val frLocale = "locale=fr_FR; Domain=.facebook.com; Path=/; Secure"
            for (url in domains) {
                cm.setCookie(url, frLocale)
            }
            cm.flush()

            runOnUiThread {
                if (count > 0) {
                    toast("Injected $count cookies (FR) → /pages")
                    webView.postDelayed({ loadUrlFrench(TARGET_URL) }, 300)
                } else {
                    toast("Invalid cookie format!")
                }
            }
        }
    }

    // ==========================================
    // ULTRA-FAST CLEAR DATA
    // ==========================================
    private fun clearAllBrowserData() {
        webView.stopLoading()
        val cm = CookieManager.getInstance()
        cm.removeAllCookies {
            cm.flush()
            runOnUiThread {
                WebStorage.getInstance().deleteAllData()
                webView.clearCache(true)
                webView.clearHistory()
                webView.clearFormData()
                enforceFrenchLocaleCookie()
                webView.loadUrl("about:blank")
                etUrl.setText("")
                toast("🧹 Data Cleared!")
            }
        }
    }

    // ==========================================
    // PROXY SUPPORT (HTTP / HTTPS / SOCKS5 + Auth)
    // ==========================================
    private fun showProxyDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_proxy, null)
        val rbHttp = view.findViewById<RadioButton>(R.id.rbHttp)
        val rbSocks5 = view.findViewById<RadioButton>(R.id.rbSocks5)
        val etProxy = view.findViewById<EditText>(R.id.etProxyString)
        val btnOff = view.findViewById<TextView>(R.id.btnProxyOff)
        val btnConnect = view.findViewById<TextView>(R.id.btnProxyConnect)

        val savedType = prefs.getString("proxy_type", "http")
        if (savedType == "socks5") rbSocks5.isChecked = true else rbHttp.isChecked = true
        etProxy.setText(prefs.getString("proxy_raw", ""))

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        btnOff.setOnClickListener {
            disableProxy()
            dialog.dismiss()
        }

        btnConnect.setOnClickListener {
            val raw = etProxy.text.toString().trim()
            if (raw.isEmpty()) {
                toast("Enter ip:port first!")
                return@setOnClickListener
            }
            val scheme = if (rbSocks5.isChecked) "socks5" else "http"
            applyProxy(scheme, raw, save = true)
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun restoreSavedProxyIfEnabled() {
        val enabled = prefs.getBoolean("proxy_enabled", false)
        val raw = prefs.getString("proxy_raw", "") ?: ""
        val scheme = prefs.getString("proxy_type", "http") ?: "http"
        if (enabled && raw.isNotBlank()) {
            applyProxy(scheme, raw, save = false)
        } else {
            updateProxyButtonUi(false)
        }
    }

    private fun parseProxyInput(raw: String): Triple<String, String, String>? {
        val clean = raw
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("socks5://")
            .trim()

        if (clean.contains("@")) {
            val atParts = clean.split("@", limit = 2)
            val authParts = atParts[0].split(":", limit = 2)
            val hostPort = atParts[1]
            if (hostPort.contains(":")) {
                val u = authParts.getOrElse(0) { "" }
                val p = authParts.getOrElse(1) { "" }
                return Triple(hostPort, u, p)
            }
            return null
        }

        val parts = clean.split(":")
        return when {
            parts.size == 2 -> Triple("${parts[0]}:${parts[1]}", "", "")
            parts.size >= 4 -> Triple("${parts[0]}:${parts[1]}", parts[2], parts.drop(3).joinToString(":"))
            else -> null
        }
    }

    private fun applyProxy(scheme: String, raw: String, save: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            toast("In-app proxy not supported on this WebView; use system VPN/Proxy")
            return
        }

        val parsed = parseProxyInput(raw)
        if (parsed == null) {
            toast("Invalid proxy! Use ip:port or ip:port:user:pass")
            return
        }

        val (hostPort, user, pass) = parsed
        proxyUser = user
        proxyPass = pass

        val proxyRule = "$scheme://$hostPort"
        try {
            val config = ProxyConfig.Builder()
                .addProxyRule(proxyRule)
                .build()

            ProxyController.getInstance().setProxyOverride(
                config,
                { it.run() },
                {
                    proxyActive = true
                    if (save) {
                        prefs.edit()
                            .putBoolean("proxy_enabled", true)
                            .putString("proxy_type", scheme)
                            .putString("proxy_raw", raw)
                            .apply()
                    }
                    runOnUiThread {
                        updateProxyButtonUi(true)
                        toast("Proxy ON: $hostPort")
                    }
                }
            )
        } catch (e: Exception) {
            toast("Proxy error: ${e.message}")
        }
    }

    private fun disableProxy() {
        proxyActive = false
        proxyUser = ""
        proxyPass = ""
        prefs.edit().putBoolean("proxy_enabled", false).apply()

        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            try {
                ProxyController.getInstance().clearProxyOverride({ it.run() }) {
                    runOnUiThread {
                        updateProxyButtonUi(false)
                        toast("Proxy OFF (Direct / System)")
                    }
                }
                return
            } catch (_: Exception) {}
        }
        updateProxyButtonUi(false)
        toast("Proxy OFF (Direct / System)")
    }

    private fun updateProxyButtonUi(active: Boolean) {
        if (active) {
            btnProxy.text = "🌐 ON"
            btnProxy.setTextColor(Color.parseColor("#10B981"))
        } else {
            btnProxy.text = "🌐 Proxy"
            btnProxy.setTextColor(Color.parseColor("#9CA3AF"))
        }
    }

    // ==========================================
    // UTILS
    // ==========================================
    private fun getClipboardText(): String {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        if (clip != null && clip.itemCount > 0) {
            return clip.getItemAt(0).coerceToText(this).toString()
        }
        return ""
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
