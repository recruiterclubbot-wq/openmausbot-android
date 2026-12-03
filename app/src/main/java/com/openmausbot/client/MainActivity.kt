package com.openmausbot.client

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var setupLayout: LinearLayout
    private lateinit var urlInput: EditText
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingPermissionRequest: PermissionRequest? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == RESULT_OK && result.data != null) {
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        } else null
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        pendingPermissionRequest?.let { req ->
            if (granted) req.grant(req.resources) else req.deny()
        }
        pendingPermissionRequest = null
    }

    private val prefs by lazy { getSharedPreferences("omb_client", MODE_PRIVATE) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#121212")

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isVerticalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = "$userAgentString OpenMausBotAndroid/1.0"
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                try {
                    val req = DownloadManager.Request(Uri.parse(url))
                    req.setMimeType(mimeType)
                    val cookies = CookieManager.getInstance().getCookie(url)
                    if (!cookies.isNullOrEmpty()) req.addRequestHeader("Cookie", cookies)
                    req.addRequestHeader("User-Agent", userAgent)
                    req.setTitle(URLUtil.guessFileName(url, contentDisposition, mimeType))
                    req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    req.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        URLUtil.guessFileName(url, contentDisposition, mimeType)
                    )
                    val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(req)
                    Toast.makeText(this@MainActivity, "Скачивание начато...", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Не удалось скачать файл", Toast.LENGTH_SHORT).show()
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val target = request?.url ?: return false
                    val saved = prefs.getString("server_url", null) ?: return false
                    val savedHost = Uri.parse(saved).host
                    if (target.host != null && savedHost != null && target.host != savedHost) {
                        startActivity(Intent(Intent.ACTION_VIEW, target))
                        return true
                    }
                    return false
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        showSetup("Нет связи с сервером. Введите актуальную ссылку:")
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = filePathCallback
                    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf", "*/*"))
                    }
                    fileChooserLauncher.launch(Intent.createChooser(intent, "Выбрать фото или файл"))
                    return true
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request ?: return
                    if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            request.grant(request.resources)
                        } else {
                            pendingPermissionRequest = request
                            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    } else {
                        request.grant(request.resources)
                    }
                }
            }
        }

        // Setup screen
        setupLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val title = TextView(this).apply {
            text = "OpenMausBot"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }

        val subtitle = TextView(this).apply {
            text = "Вставьте ссылку на ваш сервер (или ссылку /pair#code=...)"
            textSize = 14f
            setTextColor(Color.parseColor("#AAAAAA"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(20))
        }

        urlInput = EditText(this).apply {
            hint = "https://..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#666666"))
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setSingleLine(true)
        }

        val connectBtn = Button(this).apply {
            text = "Подключиться"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1084FE"))
            setOnClickListener {
                val raw = urlInput.text.toString().trim()
                if (raw.isNotEmpty()) {
                    val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                    saveAndLoad(normalized)
                }
            }
        }
        val connectParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) }

        setupLayout.addView(title)
        setupLayout.addView(subtitle)
        setupLayout.addView(urlInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setupLayout.addView(connectBtn, connectParams)

        root.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(setupLayout, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        setContentView(root)

        val savedUrl = prefs.getString("server_url", null)
        if (!savedUrl.isNullOrBlank()) {
            setupLayout.visibility = View.GONE
            webView.loadUrl(savedUrl)
        } else {
            showSetup(null)
        }
    }

    private fun saveAndLoad(url: String) {
        prefs.edit().putString("server_url", url).apply()
        setupLayout.visibility = View.GONE
        webView.loadUrl(url)
    }

    private fun showSetup(errorMsg: String?) {
        urlInput.setText(prefs.getString("server_url", "") ?: "")
        if (errorMsg != null) {
            urlInput.error = errorMsg
        }
        setupLayout.visibility = View.VISIBLE
    }

    private fun showUrlDialog() {
        val input = EditText(this).apply {
            setText(prefs.getString("server_url", "") ?: "")
            hint = "https://..."
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Сервер OpenMausBot")
            .setView(input)
            .setPositiveButton("Открыть") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isNotEmpty()) {
                    val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
                    saveAndLoad(normalized)
                }
            }
            .setNeutralButton("Обновить") { _, _ -> webView.reload() }
            .setNegativeButton("Отмена", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (setupLayout.visibility == View.GONE && webView.canGoBack()) {
            webView.goBack()
        } else {
            showUrlDialog()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
