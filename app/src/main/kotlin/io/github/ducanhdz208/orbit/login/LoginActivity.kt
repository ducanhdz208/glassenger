package io.github.ducanhdz208.orbit.login

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.ducanhdz208.orbit.engine.Engine
import io.github.ducanhdz208.orbit.orbit
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Facebook's own login page, once. The password goes from the person to Facebook; Orbit reads nothing of the page
 * and only takes the cookies that prove the login. It is the only web page in the app.
 */
class LoginActivity : ComponentActivity() {

    private lateinit var page: WebView
    private var done = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(clear, clear)
        page = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = Engine.browser()
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            // Facebook serves its page for computers here. This makes it as wide as the phone.
            settings.useWideViewPort = false
            webViewClient = Guide()
        }
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.WHITE); addView(page) }
        setContentView(frame)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
            val room = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(room.left, room.top, room.right, room.bottom)
            WindowInsetsCompat.CONSUMED
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = if (page.canGoBack()) page.goBack() else finish()
        })
        CookieManager.getInstance().removeAllCookies { page.loadUrl(START) }
    }

    override fun onDestroy() {
        // The login lives on in the engine alone, and there encrypted.
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        page.destroy()
        super.onDestroy()
    }

    private inner class Guide : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame || isFacebook(request.url)) return false
            if (request.url.scheme == "https") runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = look(url)

        override fun onPageFinished(view: WebView, url: String) = look(url)
    }

    /** The login is complete once Facebook shows its start page or the messages, and not a question in between. */
    private fun look(url: String) {
        if (done || !ARRIVED.matches(url)) return
        val cookies = CookieManager.getInstance().getCookie("https://www.facebook.com").orEmpty().split(';')
            .mapNotNull { it.trim().split('=', limit = 2).takeIf { pair -> pair.size == 2 }?.let { (name, value) -> name to value } }.toMap()
        if (NEEDED.any { cookies[it].isNullOrEmpty() }) return
        done = true
        page.stopLoading()
        orbit.accounts.login(
            cookies.getValue("c_user"), Json.encodeToString(MapSerializer(String.serializer(), String.serializer()), cookies), intent.getBooleanExtra(ADDING, false),
        )
        finish()
    }

    private fun isFacebook(uri: Uri): Boolean {
        val host = uri.host ?: return false
        return uri.scheme == "https" && (host == "facebook.com" || host.endsWith(".facebook.com"))
    }

    companion object {
        private const val ADDING = "adding"

        /** [adding] keeps the accounts that are there and makes room for one more. */
        fun open(context: Context, adding: Boolean = false) =
            context.startActivity(Intent(context, LoginActivity::class.java).putExtra(ADDING, adding))

        private const val START = "https://www.facebook.com/messages/"
        private val NEEDED = listOf("c_user", "xs", "datr")
        private val ARRIVED = Regex("""https://www\.facebook\.com/(messages/?.*)?(\?[^#]*)?(#.*)?""")
    }
}
