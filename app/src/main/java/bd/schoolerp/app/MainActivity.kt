package bd.schoolerp.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.webkit.PermissionRequest
import android.widget.ImageView
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/** The school ERP inside the app. Only the configured HTTPS host opens here. */
class MainActivity : Activity() {
    private val base = "https://att.hajiganjexpress.com"
    private var cameraRequest: PermissionRequest? = null
    private var web: WebView? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showWeb()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun button(res: Int, onClick: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        setPadding(dp(9), dp(9), dp(9), dp(9))
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        setOnClickListener { onClick() }
    }

    private fun showWeb() {
        val host = Uri.parse(base).host
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val view = WebView(this)
        web = view

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0B6E4F"))
            val p = dp(8)
            setPadding(dp(16), p, p, p)
        }
        top.addView(TextView(this).apply {
            text = "স্কুল ERP"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(button(R.drawable.ic_refresh) { view.reload() })
        top.addView(button(R.drawable.ic_print) { printPage() })
        page.addView(top)

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        page.addView(progress, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4)))

        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }
        CookieManager.getInstance().setAcceptCookie(true)

        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "https" && url.host == host) return false
                if (url.scheme in listOf("https", "http", "tel", "mailto")) {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
                }
                return true
            }

            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    Toast.makeText(this@MainActivity, "ERP খোলা যায়নি। ইন্টারনেট দেখে রিফ্রেশ করুন।", Toast.LENGTH_LONG).show()
                }
            }

            override fun onPageFinished(v: WebView, url: String?) {
                CookieManager.getInstance().flush()
            }
        }

        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, value: Int) {
                progress.progress = value
                progress.visibility = if (value >= 100) View.INVISIBLE else View.VISIBLE
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    val ours = request.origin.host == host && request.origin.scheme == "https"
                    if (!ours || PermissionRequest.RESOURCE_VIDEO_CAPTURE !in request.resources) {
                        request.deny()
                    } else if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                    } else {
                        cameraRequest?.deny()
                        cameraRequest = request
                        requestPermissions(arrayOf(Manifest.permission.CAMERA), 202)
                    }
                }
            }

            override fun onShowFileChooser(v: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    startActivityForResult(params.createIntent(), 201)
                    true
                } catch (_: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }

        view.setDownloadListener { url, userAgent, disposition, mime, _ ->
            val uri = Uri.parse(url)
            if (uri.scheme != "https" || uri.host != host) return@setDownloadListener
            runCatching {
                val name = URLUtil.guessFileName(url, disposition, mime)
                val request = DownloadManager.Request(uri)
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                    .addRequestHeader("User-Agent", userAgent)
                    .setMimeType(mime)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                else request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name)
                getSystemService(DownloadManager::class.java).enqueue(request)
                Toast.makeText(this, "ডাউনলোড শুরু হয়েছে", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(this, "ডাউনলোড করা যায়নি", Toast.LENGTH_LONG).show() }
        }

        page.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
        view.loadUrl(base)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 202) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            cameraRequest?.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
        } else {
            cameraRequest?.deny()
        }
        cameraRequest = null
    }

    private fun printPage() {
        val view = web ?: return
        getSystemService(PrintManager::class.java)
            .print("School ERP", view.createPrintDocumentAdapter("School ERP"), PrintAttributes.Builder().build())
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 201) return
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
        fileCallback = null
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (web?.canGoBack() == true) web?.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }
}
