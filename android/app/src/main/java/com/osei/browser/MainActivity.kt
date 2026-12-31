package com.osei.browser

import android.app.Activity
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView
    private var mobileUserAgent: String = ""
    private var pageReader: TextToSpeech? = null
    private val voiceRequestCode = 7101
    private fun desktopUserAgent(value: String): String = value.replace(Regex("\\(Linux; Android [^)]*\\)"), "(Windows NT 10.0; Win64; x64)").replace("; wv", "")
    private val blue = Color.rgb(28, 83, 190)
    private val navy = Color.rgb(10, 25, 54)
    private val prefs by lazy { getSharedPreferences("osei_browser_settings", MODE_PRIVATE) }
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
        web = WebView(this)
        web.settings.javaScriptEnabled = prefs.getBoolean("javascript", true)
        mobileUserAgent = web.settings.userAgentString
        web.settings.userAgentString = if (prefs.getBoolean("desktop_site", false)) desktopUserAgent(mobileUserAgent) else mobileUserAgent
        web.settings.setSupportZoom(true)
        web.settings.builtInZoomControls = true
        web.settings.displayZoomControls = false
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(android.net.Uri.parse(url)).apply {
                    setTitle(fileName)
                    setDescription("Downloading with Osei Browser")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    addRequestHeader("User-Agent", userAgent)
                    CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                    mimeType?.let { setMimeType(it) }
                }
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                android.widget.Toast.makeText(this, "Download started: $fileName", android.widget.Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                android.widget.Toast.makeText(this, "Unable to start download: ${error.message}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme
                return scheme != "https" && scheme != "http"
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (!address.hasFocus()) address.setText(url)
                if (url.startsWith("http")) saveItem("history", (view.title ?: url) + "\n" + url)
                syncNavigation()
            }
        }
        root.addView(web, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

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
        if (requestCode == voiceRequestCode && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) { address.setText(spoken); navigate() }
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
            setOnCheckedChangeListener { _, value -> prefs.edit().putBoolean("ai_quick_access", value).apply() }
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
            .setPositiveButton("Open AI assistant") { _, _ ->
                if (prefs.getBoolean("ai_enabled", true)) web.loadUrl(urls[prefs.getInt("ai_provider", 0).coerceIn(0, urls.lastIndex)])
                else android.widget.Toast.makeText(this, "Turn on AI assistant first.", android.widget.Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Done", null).show()
    }

    private fun showSavedList(key: String, heading: String) {
        val items = savedItems(key).toList().sortedDescending()
        if (items.isEmpty()) { android.app.AlertDialog.Builder(this).setTitle(heading).setMessage("Nothing saved yet.").setPositiveButton("OK", null).show(); return }
        val labels = items.map { it.substringBefore("\\n") }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle(heading).setItems(labels) { _, index -> val url = items[index].substringAfter("\\n", ""); if (url.startsWith("http")) web.loadUrl(url) }.setNegativeButton("Close", null).show()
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
        android.app.AlertDialog.Builder(this).setTitle("Tabs").setMessage("Multiple independent tabs are not available yet.").setPositiveButton("Open home page") { _, _ -> web.loadUrl(homeUrl()) }.setNegativeButton("Close", null).show()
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
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("javascript", checked).apply(); web.settings.javaScriptEnabled = checked }
        }
        panel.addView(js)
        val desktop = Switch(this).apply {
            text = "Desktop site"; textSize = 15f; setTextColor(Color.rgb(20, 35, 60))
            isChecked = prefs.getBoolean("desktop_site", false)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("desktop_site", checked).apply()
                web.settings.userAgentString = if (checked) desktopUserAgent(mobileUserAgent) else mobileUserAgent
                web.reload()
            }
        }
        panel.addView(desktop)
        row("Voice Settings", "Voice search, language and read pages aloud") { showVoiceSettings() }
        row("AI Settings", "Choose an AI assistant and manage quick access") { showAiSettings() }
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
                    web.clearCache(true); web.clearHistory(); web.clearFormData()
                    android.webkit.WebStorage.getInstance().deleteAllData()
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
        else super.onBackPressed()
    }

    override fun onDestroy() {
        pageReader?.stop()
        pageReader?.shutdown()
        if (this::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
