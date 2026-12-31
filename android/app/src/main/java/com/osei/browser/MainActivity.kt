package com.osei.browser

import androidx.activity.ComponentActivity
import androidx.browser.customtabs.CustomTabsIntent
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import java.util.Locale
import org.json.JSONTokener
import android.os.Bundle
import android.os.Message
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebSettings
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.webkit.GeolocationPermissions
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.app.DownloadManager
import android.os.Environment
import android.webkit.DownloadListener
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Switch
import android.widget.ScrollView
import android.widget.FrameLayout
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var webContainer: FrameLayout
    private val tabs = mutableListOf<WebView>()
    private lateinit var address: EditText
    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView
    private lateinit var aiButton: TextView
    private var mobileUserAgent: String = ""
    private var pageReader: TextToSpeech? = null
    private val voiceRequestCode = 7101
    private val webPermissionRequestCode = 7102
    private val locationRequestCode = 7103
    private val notificationRequestCode = 7104
    private var pendingWebPermission: PermissionRequest? = null
    private var pendingWebResources: Array<String> = emptyArray()
    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private fun desktopUserAgent(value: String): String {
        val chromeVersion = Regex("Chrome/[0-9.]+").find(value)?.value ?: "Chrome/120.0.0.0"
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chromeVersion Safari/537.36"
    }

    private fun applyDesktopMode(page: WebView, enabled: Boolean) {
        page.settings.userAgentString = if (enabled) desktopUserAgent(mobileUserAgent) else mobileUserAgent
        page.settings.useWideViewPort = true
        page.settings.loadWithOverviewMode = enabled
        page.settings.textZoom = 100
        page.settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        page.settings.setSupportZoom(true)
        page.settings.builtInZoomControls = true
        page.settings.displayZoomControls = false
    }
    private val blue = Color.rgb(28, 83, 190)
    private val navy = Color.rgb(10, 25, 54)
    private val prefs by lazy { getSharedPreferences("osei_browser_settings", MODE_PRIVATE) }
    private val firebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val credentialManager by lazy { CredentialManager.create(this) }
    private fun savedItems(key: String): MutableSet<String> = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
    private fun saveItem(key: String, value: String) { if (value.isNotBlank()) { val items = savedItems(key); items.add(value); prefs.edit().putStringSet(key, items).apply() } }
    private fun homeUrl() = prefs.getString("home", "https://www.google.com") ?: "https://www.google.com"
    private fun searchUrl(q: String): String { val host = when (prefs.getString("search", "Google")) { "Bing" -> "https://www.bing.com/search?q="; "DuckDuckGo" -> "https://duckduckgo.com/?q="; "Yahoo" -> "https://search.yahoo.com/search?p="; else -> "https://www.google.com/search?q=" }; return host + android.net.Uri.encode(q) }

    private fun rounded(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = radius }

    private fun target(value: String): String {
        val input = value.trim()
        if (input.isEmpty()) return "https://www.google.com"
        if (input.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*"))) {
            return if (input.startsWith("https://") || input.startsWith("http://")) input
            else searchUrl(input)
        }
        return if (input.contains(" ") || !input.contains(".")) {
            searchUrl(input)
        } else "https://$input"
    }

    private fun action(text: String, description: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            contentDescription = description
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(37, 62, 105), 18f)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(44, 44).apply { marginEnd = 6 }
        }

    private fun syncNavigation() {
        if (!this::web.isInitialized) return
        backButton.alpha = if (web.canGoBack()) 1f else .45f
        forwardButton.alpha = if (web.canGoForward()) 1f else .45f
    }

    private fun navigate() {
        web.loadUrl(target(address.text.toString()))
        address.clearFocus()
    }

    private fun createWebView(): WebView {
        val page = WebView(this)
        page.settings.javaScriptEnabled = prefs.getBoolean("javascript", true)
        if (mobileUserAgent.isBlank()) mobileUserAgent = page.settings.userAgentString
        applyDesktopMode(page, prefs.getBoolean("desktop_site", false))
        page.settings.domStorageEnabled = true; page.settings.allowFileAccess = false; page.settings.allowContentAccess = false
        page.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        page.settings.javaScriptCanOpenWindowsAutomatically = true
        page.settings.setSupportMultipleWindows(true)
        page.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(android.net.Uri.parse(url)).apply {
                    setTitle(fileName); setDescription("Downloading with Osei Browser")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    addRequestHeader("User-Agent", userAgent); CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                    mimeType?.let { setMimeType(it) }
                }
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                android.widget.Toast.makeText(this, "Download started: $fileName", android.widget.Toast.LENGTH_SHORT).show()
            } catch (error: Exception) { android.widget.Toast.makeText(this, "Unable to start download: ${error.message}", android.widget.Toast.LENGTH_LONG).show() }
        }
        page.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (request.origin.scheme != "https") {
                        request.deny()
                        return@runOnUiThread
                    }
                    val missing = request.resources.filter { resource ->
                        when (resource) {
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            else -> true
                        }
                    }
                    if (missing.isEmpty()) request.grant(request.resources)
                    else {
                        pendingWebPermission = request
                        pendingWebResources = missing.toTypedArray()
                        val permissions = missing.mapNotNull { resource ->
                            when (resource) {
                                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> android.Manifest.permission.RECORD_AUDIO
                                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> android.Manifest.permission.CAMERA
                                else -> null
                            }
                        }.distinct().toTypedArray()
                        if (permissions.isEmpty()) request.deny() else requestPermissions(permissions, webPermissionRequestCode)
                    }
                }
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                if (!origin.startsWith("https://")) {
                    callback.invoke(origin, false, false)
                    return
                }
                if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), locationRequestCode)
                }
            }

            override fun onShowFileChooser(view: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = callback
                val intent = params?.createIntent() ?: Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                return try {
                    startActivityForResult(intent, 7105)
                    true
                } catch (_: Exception) {
                    fileChooserCallback?.onReceiveValue(null)
                    fileChooserCallback = null
                    false
                }
            }

            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                if (resultMsg == null) return false
                val popup = createWebView()
                tabs.add(popup)
                web = popup
                webContainer.removeAllViews()
                webContainer.addView(popup, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = popup
                resultMsg.sendToTarget()
                syncNavigation()
                return true
            }

            override fun onCloseWindow(window: WebView) {
                if (tabs.contains(window) && tabs.size > 1) {
                    val index = tabs.indexOf(window)
                    tabs.remove(window)
                    webContainer.removeView(window)
                    window.destroy()
                    switchTab((index - 1).coerceAtLeast(0))
                } else if (tabs.contains(window)) {
                    window.loadUrl(homeUrl())
                }
            }
        }
        page.webViewClient = object : WebViewClient() {
            private fun isGoogleAuthentication(uri: Uri): Boolean {
                val host = (uri.host ?: "").lowercase(Locale.ROOT)
                return uri.scheme == "https" && (
                    host == "accounts.google.com" ||
                    host == "consent.google.com" ||
                    host == "myaccount.google.com"
                )
            }

            private fun openExternal(uri: Uri): Boolean {
                return try {
                    // Google blocks OAuth inside embedded WebViews. A Custom Tab is the
                    // secure supported route. It does not automatically close when Google
                    // sign-in finishes; the user closes the tab to return to Osei Browser.
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "Google sign-in opened securely. After signing in, press Back to return to Osei Browser.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    CustomTabsIntent.Builder()
                        .setShowTitle(true)
                        .setToolbarColor(navy)
                        .build()
                        .launchUrl(this@MainActivity, uri)
                    true
                } catch (_: Exception) {
                    android.widget.Toast.makeText(this@MainActivity, "A supported browser is needed to complete Google sign-in.", android.widget.Toast.LENGTH_LONG).show()
                    true
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame && isGoogleAuthentication(request.url)) return openExternal(request.url)
                return request.url.scheme != "https" && request.url.scheme != "http"
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                val uri = Uri.parse(url)
                if (isGoogleAuthentication(uri)) return openExternal(uri)
                return uri.scheme != "https" && uri.scheme != "http"
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (view === web) { if (!address.hasFocus()) address.setText(url); syncNavigation() }
                if (url.startsWith("http")) saveItem("history", (view.title ?: url) + "\n" + url)
            }
        }
        return page
    }

    private fun createTab(url: String = homeUrl()) {
        val page = createWebView(); tabs.add(page); web = page
        webContainer.removeAllViews(); webContainer.addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        page.loadUrl(url); if (this::address.isInitialized) address.setText(url); syncNavigation()
    }

    private fun switchTab(index: Int) {
        if (index !in tabs.indices) return
        web = tabs[index]; webContainer.removeAllViews()
        webContainer.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        address.setText(web.url ?: ""); syncNavigation()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 12)
            setBackgroundColor(navy)
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.osei_icon_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(3, 3, 3, 3)
            background = rounded(navy, 15f)
            contentDescription = "Osei Browser logo"
            layoutParams = LinearLayout.LayoutParams(46, 46).apply { marginEnd = 11 }
        }
        val brandText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brandText.addView(TextView(this).apply {
            text = "Osei Browser"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        brandText.addView(TextView(this).apply {
            text = "BROWSE BEYOND LIMITS"
            textSize = 9f
            letterSpacing = .12f
            setTextColor(Color.rgb(166, 190, 226))
        })
        brandRow.addView(logo)
        brandRow.addView(brandText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        brandRow.addView(TextView(this).apply {
            text = "⋮"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener { showSettings() }
        }, LinearLayout.LayoutParams(42, 46))
        header.addView(brandRow)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 13, 0, 0)
        }
        backButton = action("‹", "Back") { if (web.canGoBack()) web.goBack() }
        forwardButton = action("›", "Forward") { if (web.canGoForward()) web.goForward() }
        val reload = action("↻", "Reload") { web.reload() }
        val home = action("⌂", "Home") { web.loadUrl(homeUrl()) }
        controls.addView(backButton)
        controls.addView(forwardButton)
        controls.addView(reload)
        controls.addView(home)
        controls.addView(action("★", "Bookmark this page") { val url = web.url ?: return@action; val title = web.title?.takeIf { it.isNotBlank() } ?: url; saveItem("bookmarks", title + "\n" + url); android.widget.Toast.makeText(this, "Bookmark saved", android.widget.Toast.LENGTH_SHORT).show() })
        controls.addView(action("▤", "Tabs") { showTabs() })
        controls.addView(action("🎙", "Voice search") { startVoiceSearch() })
        aiButton = action("AI", "Open selected AI assistant") { openAiAssistant() }
        aiButton.visibility = if (prefs.getBoolean("ai_quick_access", true)) View.VISIBLE else View.GONE
        controls.addView(aiButton)
        header.addView(controls)

        val addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(9, 4, 5, 4)
            background = rounded(Color.rgb(29, 49, 82), 14f)
        }
        address = EditText(this).apply {
            hint = "Search or enter a website"
            maxLines = 1
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(174, 190, 215))
            setBackgroundColor(Color.TRANSPARENT)
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine(true)
            setPadding(7, 5, 5, 5)
        }
        val go = Button(this).apply {
            text = "Go"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(blue, 11f)
            setOnClickListener { navigate() }
        }
        addressRow.addView(TextView(this).apply {
            text = "⌕"
            textSize = 22f
            setTextColor(Color.rgb(120, 210, 175))
        })
        addressRow.addView(address, LinearLayout.LayoutParams(0, 46, 1f))
        addressRow.addView(go, LinearLayout.LayoutParams(58, 40))
        header.addView(addressRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 12 })
        root.addView(header)

        pageReader = TextToSpeech(this) { status -> if (status == TextToSpeech.SUCCESS) pageReader?.setLanguage(Locale.getDefault()) }
        webContainer = FrameLayout(this)
        root.addView(webContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        val initialUrl = if (savedInstanceState == null) {
            val shortcutUrl = intent.getStringExtra("shortcut_url")
            if (!shortcutUrl.isNullOrBlank()) target(shortcutUrl) else homeUrl()
        } else homeUrl()
        createTab(initialUrl)
        address.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE) {
                navigate()
                true
            } else false
        }
        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState)
            syncNavigation()
        } else {
            val shortcutUrl = intent.getStringExtra("shortcut_url")
            web.loadUrl(if (!shortcutUrl.isNullOrBlank()) target(shortcutUrl) else homeUrl())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("shortcut_url")?.takeIf { it.isNotBlank() }?.let { web.loadUrl(target(it)) }
    }


    private fun startVoiceSearch() {
        if (!prefs.getBoolean("voice_search", true)) {
            android.widget.Toast.makeText(this, "Voice search is turned off in Voice Settings.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.getString("voice_language", Locale.getDefault().toLanguageTag()))
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a search or website address")
        }
        try { startActivityForResult(intent, voiceRequestCode) }
        catch (_: Exception) { android.widget.Toast.makeText(this, "Voice search is not available on this device.", android.widget.Toast.LENGTH_LONG).show() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7105) {
            val result = if (resultCode == RESULT_OK) data?.data?.let { arrayOf(it) } else null
            fileChooserCallback?.onReceiveValue(result)
            fileChooserCallback = null
        }
        if (requestCode == voiceRequestCode && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) { address.setText(spoken); navigate() }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            webPermissionRequestCode -> {
                val request = pendingWebPermission
                if (request != null) {
                    val granted = request.resources.filter { resource ->
                        val permission = when (resource) {
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> android.Manifest.permission.RECORD_AUDIO
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> android.Manifest.permission.CAMERA
                            else -> null
                        }
                        permission != null && checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    }.toTypedArray()
                    if (granted.isNotEmpty()) request.grant(granted) else request.deny()
                }
                pendingWebPermission = null
                pendingWebResources = emptyArray()
            }
            locationRequestCode -> {
                val allowed = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                pendingGeoCallback?.invoke(pendingGeoOrigin, allowed, false)
                pendingGeoCallback = null
                pendingGeoOrigin = null
            }
            notificationRequestCode -> {
                val allowed = Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED
                android.widget.Toast.makeText(this, if (allowed) "Notifications permission enabled." else "Notifications permission was not granted.", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun readPageAloud() {
        if (!prefs.getBoolean("read_aloud", true)) {
            android.widget.Toast.makeText(this, "Read aloud is turned off in Voice Settings.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        web.evaluateJavascript("(document.body ? document.body.innerText : document.title).slice(0, 4000)") { raw ->
            val text = try { JSONTokener(raw).nextValue() as? String } catch (_: Exception) { null }
            if (text.isNullOrBlank()) android.widget.Toast.makeText(this, "There is no page text to read.", android.widget.Toast.LENGTH_SHORT).show()
            else pageReader?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "osei-page-read")
        }
    }

    private fun showVoiceSettings() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 8) }
        val voice = Switch(this).apply {
            text = "Voice search"; isChecked = prefs.getBoolean("voice_search", true)
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean("voice_search", value).apply() }
        }
        val read = Switch(this).apply {
            text = "Read pages aloud"; isChecked = prefs.getBoolean("read_aloud", true)
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean("read_aloud", value).apply() }
        }
        panel.addView(voice); panel.addView(read)
        val languages = arrayOf("Device default", "English (US)", "English (UK)", "French", "Spanish")
        val codes = arrayOf(Locale.getDefault().toLanguageTag(), "en-US", "en-GB", "fr-FR", "es-ES")
        val selected = codes.indexOf(prefs.getString("voice_language", codes[0])).coerceAtLeast(0)
        android.app.AlertDialog.Builder(this).setTitle("Voice Settings").setView(panel)
            .setNeutralButton("Voice language") { _, _ ->
                android.app.AlertDialog.Builder(this).setTitle("Choose voice language")
                    .setSingleChoiceItems(languages, selected) { d, n -> prefs.edit().putString("voice_language", codes[n]).apply(); d.dismiss(); showVoiceSettings() }
                    .setNegativeButton("Cancel", null).show()
            }.setPositiveButton("Read this page") { _, _ -> readPageAloud() }
            .setNegativeButton("Done", null).show()
    }

    private fun openAiAssistant() {
        if (!prefs.getBoolean("ai_enabled", true)) {
            android.widget.Toast.makeText(this, "Enable AI assistant in AI Settings first.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val urls = arrayOf("https://gemini.google.com", "https://chatgpt.com", "https://copilot.microsoft.com", "https://www.perplexity.ai")
        val index = prefs.getInt("ai_provider", 0).coerceIn(0, urls.lastIndex)
        createTab(urls[index])
    }

    private fun showAiSettings() {
        val providers = arrayOf("Google Gemini", "ChatGPT", "Microsoft Copilot", "Perplexity")
        val urls = arrayOf("https://gemini.google.com", "https://chatgpt.com", "https://copilot.microsoft.com", "https://www.perplexity.ai")
        val current = prefs.getInt("ai_provider", 0).coerceIn(0, providers.lastIndex)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 8) }
        val enabled = Switch(this).apply {
            text = "Enable AI assistant"; isChecked = prefs.getBoolean("ai_enabled", true)
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean("ai_enabled", value).apply() }
        }
        val suggestions = Switch(this).apply {
            text = "Show AI quick access"; isChecked = prefs.getBoolean("ai_quick_access", true)
            setOnCheckedChangeListener { _, value ->
                prefs.edit().putBoolean("ai_quick_access", value).apply()
                if (this@MainActivity::aiButton.isInitialized) aiButton.visibility = if (value) View.VISIBLE else View.GONE
            }
        }
        panel.addView(enabled); panel.addView(suggestions)
        android.app.AlertDialog.Builder(this).setTitle("AI Settings")
            .setMessage("Selected assistant: " + providers[current] + "\nChoose a provider below. AI services open as websites; no paid API key is required by Osei Browser.")
            .setView(panel)
            .setNeutralButton("Choose AI provider") { _, _ ->
                android.app.AlertDialog.Builder(this).setTitle("Choose AI assistant")
                    .setSingleChoiceItems(providers, current) { d, n ->
                        prefs.edit().putInt("ai_provider", n).apply()
                        d.dismiss()
                        showAiSettings()
                    }.setNegativeButton("Cancel", null).show()
            }
            .setPositiveButton("Open AI assistant") { _, _ -> openAiAssistant() }
            .setNegativeButton("Done", null).show()
    }

    private fun showSavedList(key: String, heading: String) {
        val items = savedItems(key).toList().sortedDescending()
        if (items.isEmpty()) { android.app.AlertDialog.Builder(this).setTitle(heading).setMessage("Nothing saved yet.").setPositiveButton("OK", null).show(); return }
        val labels = items.map { it.substringBefore("\n") }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle(heading).setItems(labels) { _, index ->
            val url = items[index].substringAfter("\n", "")
            if (url.startsWith("https://") || url.startsWith("http://")) web.loadUrl(url)
        }.setNegativeButton("Close", null).show()
    }

    private fun addWebsiteShortcut() {
        val url = web.url ?: homeUrl()
        val title = (web.title?.takeIf { it.isNotBlank() } ?: android.net.Uri.parse(url).host ?: "Website").take(24)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            android.app.AlertDialog.Builder(this).setTitle("Website shortcut")
                .setMessage("Pinned website shortcuts require Android 8.0 or newer. You can still bookmark this page.")
                .setPositiveButton("OK", null).show()
            return
        }
        val manager = getSystemService(ShortcutManager::class.java)
        if (!manager.isRequestPinShortcutSupported) {
            android.widget.Toast.makeText(this, "Your launcher does not support pinned shortcuts.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val launch = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("shortcut_url", url)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val shortcut = ShortcutInfo.Builder(this, "osei-site-" + url.hashCode())
            .setShortLabel(title)
            .setLongLabel("Open $title in Osei Browser")
            .setIcon(Icon.createWithResource(this, android.R.drawable.ic_menu_view))
            .setIntent(launch).build()
        manager.requestPinShortcut(shortcut, null)
    }

    private fun showTabs() {
        val labels = tabs.mapIndexed { index, page -> (if (page === web) "✓ " else "") + "${index + 1}. " + (page.title?.takeIf { it.isNotBlank() } ?: page.url ?: "New tab") }.toTypedArray()
        val choices = arrayOf("＋ New tab", "Close current tab", *labels)
        android.app.AlertDialog.Builder(this).setTitle("Osei Browser • ${tabs.size} tabs").setItems(choices) { _, which ->
            when {
                which == 0 -> createTab(homeUrl())
                which == 1 -> {
                    if (tabs.size == 1) web.loadUrl(homeUrl()) else { val index = tabs.indexOf(web); val closing = web; tabs.remove(closing); webContainer.removeView(closing); closing.destroy(); switchTab((index - 1).coerceAtLeast(0)) }
                }
                else -> switchTab(which - 2)
            }
        }.setNegativeButton("Done", null).show()
    }
    private fun showAccountSettings() {
        val user = firebaseAuth.currentUser
        val builder = android.app.AlertDialog.Builder(this).setTitle("Osei Browser Account")
        if (user != null) {
            val displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Google user"
            val email = user.email ?: "Email unavailable"
            builder.setMessage("Signed in as $displayName\\n$email")
                .setPositiveButton("Sign out") { _, _ ->
                    firebaseAuth.signOut()
                    lifecycleScope.launch {
                        try {
                            credentialManager.clearCredentialState(ClearCredentialStateRequest())
                        } catch (_: Exception) { }
                        showAccountSettings()
                    }
                }
                .setNegativeButton("Close", null)
        } else {
            builder.setMessage("Sign in to Osei Browser with your Google account.")
                .setPositiveButton("Sign in with Google") { _, _ -> signInWithGoogle() }
                .setNegativeButton("Not now", null)
        }
        builder.show()
    }

    private fun signInWithGoogle() {
        lifecycleScope.launch {
            try {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setServerClientId(getString(R.string.default_web_client_id))
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                val result = credentialManager.getCredential(
                    context = this@MainActivity,
                    request = request
                )
                val credential = result.credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
                    val firebaseCredential = GoogleAuthProvider.getCredential(googleToken.idToken, null)
                    firebaseAuth.signInWithCredential(firebaseCredential)
                        .addOnCompleteListener(this@MainActivity) { task ->
                            if (task.isSuccessful) {
                                val name = firebaseAuth.currentUser?.displayName ?: "Google user"
                                android.widget.Toast.makeText(this@MainActivity, "Welcome, $name", android.widget.Toast.LENGTH_LONG).show()
                                showAccountSettings()
                            } else {
                                val message = task.exception?.localizedMessage ?: "Google sign-in failed."
                                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                } else {
                    android.widget.Toast.makeText(this@MainActivity, "Google did not return a supported sign-in credential.", android.widget.Toast.LENGTH_LONG).show()
                }
            } catch (error: NoCredentialException) {
                // No previously authorized Google account was available for the
                // one-tap flow. Fall back to the explicit Google sign-in button flow.
                try {
                    val signInOption = GetSignInWithGoogleOption.Builder(
                        serverClientId = getString(R.string.default_web_client_id)
                    ).build()
                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(signInOption)
                        .build()
                    val fallbackResult = credentialManager.getCredential(
                        context = this@MainActivity,
                        request = fallbackRequest
                    )
                    val fallbackCredential = fallbackResult.credential
                    if (fallbackCredential is CustomCredential && fallbackCredential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                        val googleToken = GoogleIdTokenCredential.createFrom(fallbackCredential.data)
                        val firebaseCredential = GoogleAuthProvider.getCredential(googleToken.idToken, null)
                        firebaseAuth.signInWithCredential(firebaseCredential)
                            .addOnCompleteListener(this@MainActivity) { task ->
                                if (task.isSuccessful) {
                                    val name = firebaseAuth.currentUser?.displayName ?: "Google user"
                                    android.widget.Toast.makeText(this@MainActivity, "Welcome, $name", android.widget.Toast.LENGTH_LONG).show()
                                    showAccountSettings()
                                } else {
                                    val message = task.exception?.localizedMessage ?: "Google sign-in failed."
                                    android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                    } else {
                        android.widget.Toast.makeText(this@MainActivity, "Google did not return a supported sign-in credential.", android.widget.Toast.LENGTH_LONG).show()
                    }
                } catch (fallbackError: Exception) {
                    val message = fallbackError.localizedMessage ?: "Google sign-in could not start. Check Firebase Google sign-in setup."
                    android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
                }
            } catch (error: GetCredentialException) {
                val message = error.localizedMessage ?: "Google sign-in was cancelled or unavailable."
                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
            } catch (error: Exception) {
                val message = error.localizedMessage ?: "Unable to sign in with Google."
                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showSettings() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 4, 20, 4) }
        fun row(title: String, summary: String, action: () -> Unit) {
            val block = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(2, 13, 2, 13); setOnClickListener { action() } }
            block.addView(TextView(this).apply { text = title; textSize = 16f; setTypeface(null, Typeface.BOLD); setTextColor(Color.rgb(20, 35, 60)) })
            block.addView(TextView(this).apply { text = summary; textSize = 12f; setTextColor(Color.rgb(100, 115, 135)); setPadding(0, 4, 0, 0) })
            panel.addView(block)
            panel.addView(View(this).apply { setBackgroundColor(Color.rgb(230, 235, 243)) }, LinearLayout.LayoutParams(-1, 1))
        }
        val signedInUser = firebaseAuth.currentUser
        row("Osei Browser account", signedInUser?.email ?: "Sign in with Google") { showAccountSettings() }
        row("Search engine", prefs.getString("search", "Google") ?: "Google") {
            val choices = arrayOf("Google", "Bing", "DuckDuckGo", "Yahoo")
            android.app.AlertDialog.Builder(this).setTitle("Choose search engine")
                .setSingleChoiceItems(choices, choices.indexOf(prefs.getString("search", "Google"))) { d, n ->
                    prefs.edit().putString("search", choices[n]).apply(); d.dismiss(); showSettings()
                }.setNegativeButton("Cancel", null).show()
        }
        row("Homepage", homeUrl()) {
            val field = EditText(this).apply { setText(homeUrl()); hint = "https://example.com" }
            android.app.AlertDialog.Builder(this).setTitle("Set homepage").setView(field)
                .setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                    val value = field.text.toString().trim()
                    if (value.startsWith("https://") || value.startsWith("http://")) prefs.edit().putString("home", value).apply()
                    showSettings()
                }.show()
        }
        val js = Switch(this).apply {
            text = "Enable JavaScript"; textSize = 15f; setTextColor(Color.rgb(20, 35, 60))
            isChecked = prefs.getBoolean("javascript", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("javascript", checked).apply()
                tabs.forEach { it.settings.javaScriptEnabled = checked }
            }
        }
        panel.addView(js)
        val desktop = Switch(this).apply {
            text = "Desktop site"; textSize = 15f; setTextColor(Color.rgb(20, 35, 60))
            isChecked = prefs.getBoolean("desktop_site", false)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("desktop_site", checked).apply()
                tabs.forEach { page ->
                    applyDesktopMode(page, checked)
                    page.post { page.reload() }
                }
                android.widget.Toast.makeText(this@MainActivity, if (checked) "Desktop site requested. Some websites may still require a full browser." else "Mobile site enabled.", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        panel.addView(desktop)
        row("Website permissions", "Camera, microphone, location, Android notifications and files") {
            val details = "Camera and microphone: requested by secure websites when needed.\nLocation: requested by secure websites when needed.\nFiles: Android file picker opens when a website asks you to choose a file.\nDownloads: saved using Android Download Manager in Downloads.\nWebsite push notifications are not supported by this WebView browser yet."
            android.app.AlertDialog.Builder(this).setTitle("Website permissions").setMessage(details)
                .setNeutralButton("Allow notifications") { _, _ ->
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), notificationRequestCode)
                    } else android.widget.Toast.makeText(this, "Notifications permission is already available on this Android version.", android.widget.Toast.LENGTH_SHORT).show()
                }.setPositiveButton("Android app settings") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
                }.setNegativeButton("Done", null).show()
        }
        row("Voice Settings", "Voice search, language and read pages aloud") { showVoiceSettings() }
        row("AI Settings", "Choose an AI assistant and manage quick access") { showAiSettings() }
        row("Downloads", "View files downloaded by Osei Browser") {
            try { startActivity(Intent("android.intent.action.VIEW_DOWNLOADS")) }
            catch (_: Exception) { android.widget.Toast.makeText(this, "Open the Downloads app on your device to view saved files.", android.widget.Toast.LENGTH_LONG).show() }
        }
        row("Bookmarks", "Open saved websites") { showSavedList("bookmarks", "Bookmarks") }
        row("History", "Recently visited websites") { showSavedList("history", "Browsing history") }
        row("Install website / add shortcut", "Pin this website to your Android home screen") {
            android.app.AlertDialog.Builder(this).setTitle("Add website to home screen")
                .setMessage("This creates a home-screen shortcut that opens the current website in Osei Browser. It does not download the website or install it for offline use.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add shortcut") { _, _ -> addWebsiteShortcut() }.show()
        }
        row("Clear browsing data", "Clear cookies, cache, website storage and history") {
            android.app.AlertDialog.Builder(this).setTitle("Clear browsing data")
                .setMessage("This removes cookies, cached files, saved website data and browsing history. Your bookmarks and homepage setting will remain.")
                .setNegativeButton("Cancel", null).setPositiveButton("Clear data") { _, _ ->
                    tabs.forEach { page ->
                        page.clearCache(true)
                        page.clearHistory()
                        page.clearFormData()
                    }
                    android.webkit.WebStorage.getInstance().deleteAllData()
                    GeolocationPermissions.getInstance().clearAll()
                    prefs.edit().remove("history").apply()
                    android.webkit.CookieManager.getInstance().removeAllCookies {
                        android.webkit.CookieManager.getInstance().flush()
                        android.widget.Toast.makeText(this, "Browsing data cleared", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.show()
        }
        row("Help & support", "How to browse, manage shortcuts and clear data") {
            android.app.AlertDialog.Builder(this).setTitle("Osei Browser Help")
                .setMessage("Search: type a phrase or website address in the address bar.\\nDesktop site: open Settings and switch on Desktop site.\\nBookmark: tap the star button.\\nWebsite shortcut: Settings > Install website / add shortcut.\\nPrivacy: Settings > Clear browsing data.\\nSearch engine and homepage: change them in Settings.")
                .setPositiveButton("OK", null).show()
        }
        row("About Osei Browser", "Version 0.1.0 • Built by Osei AI") {
            android.app.AlertDialog.Builder(this).setTitle("Osei Browser")
                .setMessage("Version 0.1.0\nA browser by Osei AI.")
                .setPositiveButton("OK", null).show()
        }
        android.app.AlertDialog.Builder(this).setTitle("Osei Browser Settings")
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("Done", null).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        web.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (this::web.isInitialized && web.canGoBack()) web.goBack()
        else if (tabs.size > 1) { val index = tabs.indexOf(web); switchTab((index - 1).coerceAtLeast(0)) }
        else super.onBackPressed()
    }

    override fun onDestroy() {
        pageReader?.stop()
        pageReader?.shutdown()
        tabs.toList().forEach { it.stopLoading(); it.destroy() }
        tabs.clear()
        super.onDestroy()
    }
}
