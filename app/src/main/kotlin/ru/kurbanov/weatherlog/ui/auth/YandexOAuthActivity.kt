package ru.kurbanov.weatherlog.ui.auth

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import ru.kurbanov.weatherlog.BuildConfig
import org.json.JSONTokener

/**
 * Вход через Яндекс ID в WebView по implicit-flow:
 * страница OAuth возвращает access_token во фрагменте redirect_uri,
 * WebView перехватывает его и передаёт в ObservationsViewModel.
 */
class YandexOAuthActivity : Activity() {

    private lateinit var webView: WebView
    private var completed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    return handleCallback(request?.url?.toString())
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (url != null && handleCallback(url)) return
                    super.onPageStarted(view, url, favicon)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url.startsWith(REDIRECT_URI) && !completed) {
                        // Некоторые версии WebView не отдают фрагмент в onPageStarted —
                        // дочитываем полный URL страницы через JavaScript.
                        view?.evaluateJavascript("window.location.href") { value ->
                            val href = value?.let(::decodeJsString)
                            if (href != null) handleCallback(href)
                        }
                    }
                }
            }
        }
        setContentView(webView)

        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(buildAuthUrl())
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    private fun handleCallback(url: String?): Boolean {
        if (url == null || !url.startsWith(REDIRECT_URI)) return false
        val uri = Uri.parse(url)
        val params = parseParams(uri.fragment) + parseParams(uri.query)
        val token = params["access_token"]
        if (!token.isNullOrBlank()) {
            finishWithToken(token)
            return true
        }
        val error = params["error_description"] ?: params["error"]
        if (!error.isNullOrBlank()) {
            finishWithError(error)
            return true
        }
        return false
    }

    private fun parseParams(part: String?): Map<String, String> {
        if (part.isNullOrBlank()) return emptyMap()
        return part.split("&").mapNotNull { pair ->
            val index = pair.indexOf('=')
            if (index <= 0) return@mapNotNull null
            val key = Uri.decode(pair.substring(0, index))
            val value = Uri.decode(pair.substring(index + 1))
            key to value
        }.toMap()
    }

    private fun finishWithToken(token: String) {
        if (completed) return
        completed = true
        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_ACCESS_TOKEN, token),
        )
        finish()
    }

    private fun finishWithError(message: String) {
        if (completed) return
        completed = true
        setResult(
            RESULT_CANCELED,
            Intent().putExtra(EXTRA_ERROR, message),
        )
        finish()
    }

    private fun buildAuthUrl(): String = Uri.parse(AUTHORIZE_URL).buildUpon()
        .appendQueryParameter("response_type", "token")
        .appendQueryParameter("client_id", BuildConfig.YANDEX_CLIENT_ID)
        .appendQueryParameter("redirect_uri", REDIRECT_URI)
        .appendQueryParameter("force_confirm", "yes")
        .build()
        .toString()

    /** evaluateJavascript возвращает строку в JSON-кавычках. */
    private fun decodeJsString(raw: String): String? = try {
        if (raw == "null") null else JSONTokener(raw).nextValue() as? String
    } catch (e: Exception) {
        null
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ACCESS_TOKEN = "access_token"
        const val EXTRA_ERROR = "error"
        private const val AUTHORIZE_URL = "https://oauth.yandex.ru/authorize"
        private const val REDIRECT_URI = "https://oauth.yandex.ru/verification_code"
    }
}
