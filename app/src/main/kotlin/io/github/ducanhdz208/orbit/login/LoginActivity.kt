package io.github.ducanhdz208.orbit.login

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.ducanhdz208.orbit.core.LoginPage
import io.github.ducanhdz208.orbit.engine.Engine
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.GlowTheme
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    private var seen = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        page = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = Engine.browser()
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            // Facebook serves its desktop page here; wide viewport + overview mode fits modals on the phone screen.
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.javaScriptCanOpenWindowsAutomatically = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = WebChromeClient()
            webViewClient = Guide()
        }
        setContent {
            val settings by orbit.settings.state.collectAsStateWithLifecycle()
            GlowTheme(settings.look) {
                Column(Modifier.fillMaxSize().background(LocalPalette.current.ground).statusBarsPadding().imePadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = ::finish).semantics { contentDescription = "Close" },
                            Alignment.Center,
                        ) { Icon(Icons.Cross, null, size = 18.dp) }
                        Column(Modifier.padding(start = 4.dp)) {
                            Text("Log in with Facebook", style = Type.headline)
                            Text("This page is Facebook's own. It closes by itself.", style = Type.footnote, color = LocalPalette.current.secondary)
                        }
                    }
                    AndroidView({ page }, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = if (page.canGoBack()) page.goBack() else finish()
        })
        CookieManager.getInstance().removeAllCookies { page.loadUrl(START) }
        lifecycleScope.launch {
            // Facebook changes its page without always telling the browser, so it is looked at from time to time as well.
            while (isActive && !done) {
                delay(700)
                page.url?.let(::look)
            }
        }
    }

    override fun onDestroy() {
        // The login lives on in the engine alone, and there encrypted.
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        (page.parent as? ViewGroup)?.removeView(page)
        page.destroy()
        super.onDestroy()
    }

    private inner class Guide : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame || LoginPage.mayStay(request.url.toString())) return false
            if (request.url.scheme == "https") try { startActivity(Intent(Intent.ACTION_VIEW, request.url)) } catch (_: Exception) {}
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = look(url)

        override fun onPageFinished(view: WebView, url: String) = look(url)

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) orbit.note("Login page error ${error.errorCode}: ${LoginPage.plain(request.url.toString())}")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            orbit.note("Login page: renderer gone (crash=${detail.didCrash()})")
            finish()
            return true
        }
    }

    /** The login is complete once Facebook lets somebody in and does not ask anything any more. */
    private fun look(url: String) {
        if (done) return
        val jar = CookieManager.getInstance()
        val cookies = LoginPage.cookies(
            jar.getCookie("https://www.facebook.com"),
            if (LoginPage.mayStay(url)) jar.getCookie(url) else null,
        )
        val missing = NEEDED.filter { cookies[it].isNullOrEmpty() }
        val where = "Login page: ${LoginPage.plain(url)}, missing ${missing.ifEmpty { "nothing" }}"
        if (where != seen) orbit.note(where)
        seen = where
        if (missing.isNotEmpty() || !LoginPage.hasArrived(url)) return
        done = true
        page.stopLoading()
        orbit.accounts.login(
            cookies.getValue("c_user"), Json.encodeToString(MapSerializer(String.serializer(), String.serializer()), cookies), intent.getBooleanExtra(ADDING, false),
        )
        finish()
    }

    companion object {
        private const val ADDING = "adding"

        /** [adding] keeps the accounts that are there and makes room for one more. */
        fun open(context: Context, adding: Boolean = false) =
            context.startActivity(Intent(context, LoginActivity::class.java).putExtra(ADDING, adding))

        private const val START = "https://www.facebook.com/messages/"
        private val NEEDED = listOf("c_user", "xs", "datr")
    }
}
