package com.osei.browser

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.SafeBrowsingResponse
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.graphics.Color

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var address: EditText

    private fun target(value: String): String {
        val input = value.trim()
        if (input.isEmpty()) return "https://www.google.com"
        if (input.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*"))) {
            return if (input.startsWith("https://") || input.startsWith("http://")) input
            else "https://www.google.com/search?q=" + android.net.Uri.encode(input)
        }
        return if (input.contains(" ") || !input.contains(".")) {
            "https://www.google.com/search?q=" + android.net.Uri.encode(input)
        } else "https://$input"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 23, 48)
        window.navigationBarColor = Color.rgb(11, 23, 48)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(11, 23, 48))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 10, 10, 10)
            setBackgroundColor(Color.rgb(18, 36, 66))
        }
        address = EditText(this).apply {
            hint = "Search or enter website"
            singleLine = true
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setBackgroundColor(Color.rgb(26, 49, 85))
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(12, 4, 12, 4)
        }
        val go = Button(this).apply {
            text = "Go"
            setOnClickListener { web.loadUrl(target(address.text.toString())) }
        }
        bar.addView(address, LinearLayout.LayoutParams(0, 48, 1f))
        bar.addView(go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 48))
        root.addView(bar)

        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme
                return scheme != "https" && scheme != "http"
            }
            override fun onPageFinished(view: WebView, url: String) {
                address.setText(url)
            }
        }
        root.addView(web, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

        address.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) {
                web.loadUrl(target(address.text.toString()))
                true
            } else false
        }
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://www.google.com")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        web.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onBackPressed() {
        if (this::web.isInitialized && web.canGoBack()) web.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (this::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
