package io.github.ducanhdz208.glassenger.login

import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.isDark
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.core.LoginPage
import io.github.ducanhdz208.glassenger.engine.Engine
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.GlowTheme
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private enum class LoginMode { NATIVE, BROWSER, COOKIES }

/**
 * Signs in to Facebook natively via Messenger's Bloks flow, with Facebook's web page and browser cookie import kept
 * available as fallbacks if Meta asks for a web security check.
 */
class LoginActivity : ComponentActivity() {

    private var page: WebView? = null
    private var done = false
    private var seen = ""
    private var jsErrorAt = ""

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureBrowser(): WebView = page ?: WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.userAgentString = Engine.browser()
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.javaScriptCanOpenWindowsAutomatically = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    val at = LoginPage.plain(url.orEmpty())
                    if (at != jsErrorAt) {
                        jsErrorAt = at
                        val kind = consoleMessage.message().orEmpty().substringBefore(':').filter { it.isLetter() || it == ' ' }.trim().take(32)
                        glassenger.note("Login page: js error ($kind) on $at")
                    }
                }
                return false
            }
        }
        webViewClient = Guide()
        page = this
        CookieManager.getInstance().removeAllCookies { loadUrl(START) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A password or cookies stand here: no screenshot, recording or list of recent apps gets them. Password managers still fill them in.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            val settings by glassenger.settings.state.collectAsStateWithLifecycle()
            var mode by remember { mutableStateOf(LoginMode.NATIVE) }
            val input = rememberTextFieldState()
            var problem by remember { mutableStateOf("") }

            BackHandler(mode != LoginMode.NATIVE) {
                when (mode) {
                    LoginMode.COOKIES -> mode = LoginMode.BROWSER
                    LoginMode.BROWSER -> {
                        val web = page
                        if (web != null && web.canGoBack()) web.goBack() else mode = LoginMode.NATIVE
                    }
                    LoginMode.NATIVE -> Unit
                }
            }

            LaunchedEffect(mode) {
                if (mode != LoginMode.BROWSER) return@LaunchedEffect
                while (isActive && !done) {
                    delay(700)
                    page?.url?.let(::look)
                }
            }

            GlowTheme(settings.look, settings.light.isDark()) {
                val palette = LocalPalette.current
                Column(Modifier.fillMaxSize().background(palette.ground).statusBarsPadding().imePadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) {
                                when (mode) {
                                    LoginMode.NATIVE -> finish()
                                    LoginMode.BROWSER -> mode = LoginMode.NATIVE
                                    LoginMode.COOKIES -> mode = LoginMode.BROWSER
                                }
                            }.semantics { contentDescription = if (mode == LoginMode.NATIVE) "Close" else "Back" },
                            Alignment.Center,
                        ) { Icon(if (mode == LoginMode.NATIVE) Icons.Cross else Icons.Back, null, size = 18.dp) }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(
                                when (mode) {
                                    LoginMode.NATIVE -> "Log in with Facebook"
                                    LoginMode.BROWSER -> "Facebook web login"
                                    LoginMode.COOKIES -> "Use browser cookies"
                                },
                                style = Type.headline,
                            )
                            Text(
                                when (mode) {
                                    LoginMode.NATIVE -> "Sent directly to Meta. Your password isn't saved."
                                    LoginMode.BROWSER -> "This page is Facebook's own. It closes by itself."
                                    LoginMode.COOKIES -> "Paste Cookie header, JSON, or Copy as cURL"
                                },
                                style = Type.footnote,
                                color = palette.secondary,
                            )
                        }
                        when (mode) {
                            LoginMode.NATIVE -> TopAction("Browser") { mode = LoginMode.BROWSER }
                            LoginMode.BROWSER -> TopAction("Cookies") { problem = ""; mode = LoginMode.COOKIES }
                            LoginMode.COOKIES -> Unit
                        }
                    }

                    AnimatedContent(
                        mode,
                        Modifier.fillMaxWidth().weight(1f),
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "login-mode",
                    ) { shown ->
                        when (shown) {
                            LoginMode.NATIVE -> NativeLoginView(
                                onOpenBrowser = { mode = LoginMode.BROWSER },
                                onLoggedIn = ::completeRaw,
                                onNote = glassenger::note,
                            )
                            LoginMode.BROWSER -> {
                                val web = remember { ensureBrowser() }
                                AndroidView({ (web.parent as? ViewGroup)?.removeView(web); web }, Modifier.fillMaxSize())
                            }
                            LoginMode.COOKIES -> Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(12.dp)) {
                                Card(Modifier.fillMaxWidth()) {
                                    BasicTextField(
                                        input,
                                        Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 280.dp).padding(16.dp),
                                        textStyle = Type.body.copy(color = palette.ink),
                                        cursorBrush = SolidColor(palette.control),
                                        lineLimits = TextFieldLineLimits.MultiLine(4, 14),
                                        decorator = { field ->
                                            Box {
                                                if (input.text.isEmpty()) Text("c_user=...; xs=...; datr=...", color = palette.secondary)
                                                field()
                                            }
                                        },
                                    )
                                }
                                if (problem.isNotEmpty()) Text(problem, style = Type.footnoteStrong, color = palette.danger, modifier = Modifier.padding(horizontal = 4.dp))
                                val plain = rememberCardBackdrop(palette.ground)
                                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                                    LiquidButton(
                                        {
                                            val clip = getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this@LoginActivity)?.toString().orEmpty()
                                            if (clip.isNotBlank()) {
                                                input.setTextAndPlaceCursorAtEnd(clip)
                                                problem = ""
                                            }
                                        },
                                        plain,
                                        height = 50.dp,
                                        floats = false,
                                        surfaceColor = palette.fill,
                                    ) { Text("Paste", style = Type.subheadStrong) }
                                    LiquidButton(
                                        {
                                            val parsed = LoginPage.parseCookiesInput(input.text.toString())
                                            val missing = NEEDED.filter { parsed[it].isNullOrEmpty() }
                                            if (missing.isNotEmpty()) problem = "Missing ${missing.joinToString(", ")}"
                                            else complete(parsed)
                                        },
                                        plain,
                                        Modifier.weight(1f),
                                        height = 50.dp,
                                        lit = true,
                                    ) { Text("Continue", style = Type.headline, color = palette.onAccent) }
                                }
                                Text(
                                    "On a computer, open facebook.com → DevTools → Application → Cookies, or Copy as cURL from Network, then paste here.",
                                    style = Type.footnote, color = palette.secondary, modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })
    }

    override fun onDestroy() {
        page?.let { web ->
            // The login lives on in the engine alone, and there encrypted.
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
            page = null
        }
        super.onDestroy()
    }

    private inner class Guide : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame || LoginPage.mayStay(request.url.toString())) return false
            if (request.url.scheme == "https") try { startActivity(Intent(Intent.ACTION_VIEW, request.url)) } catch (_: Exception) {}
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            fitDesktop(view)
            look(url)
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            fitDesktop(view)
            look(url)
        }

        override fun onPageFinished(view: WebView, url: String) {
            fitDesktop(view)
            look(url)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) glassenger.note("Login page error ${error.errorCode}: ${LoginPage.plain(request.url.toString())}")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            glassenger.note("Login page: renderer gone (crash=${detail.didCrash()})")
            finish()
            return true
        }
    }

    /** Forces a 1024px desktop viewport scaled to fit the phone so desktop 2FA pages and modals never clip off-screen. */
    private fun fitDesktop(view: WebView) {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val widthDp = ((if (view.width > 0) view.width else resources.displayMetrics.widthPixels) / density).toInt()
        val content = LoginPage.desktopViewport(widthDp)
        view.evaluateJavascript(
            """
            (function(v){
              var apply=function(){
                var h=document.head||document.documentElement;
                if(!h)return;
                var ms=document.querySelectorAll('meta[name="viewport"]');
                if(!ms.length){
                  var n=document.createElement('meta');
                  n.name='viewport';
                  n.content=v;
                  h.appendChild(n);
                }else{
                  for(var i=0;i<ms.length;i++){
                    if(ms[i].getAttribute('content')!==v)ms[i].setAttribute('content',v);
                  }
                }
              };
              apply();
              if(!window.__glassengerVp&&document.head){
                window.__glassengerVp=new MutationObserver(apply);
                window.__glassengerVp.observe(document.head,{childList:true,subtree:true,attributes:true,attributeFilter:['content']});
              }
            })('$content');
            """.trimIndent(),
            null,
        )
    }

    /** The login is complete once Facebook lets somebody in and does not ask anything any more. */
    private fun look(url: String) {
        if (done) return
        val jar = CookieManager.getInstance()
        val cookies = LoginPage.cookies(
            jar.getCookie("https://www.facebook.com"),
            jar.getCookie("https://m.facebook.com"),
            if (LoginPage.mayStay(url)) jar.getCookie(url) else null,
        )
        val missing = NEEDED.filter { cookies[it].isNullOrEmpty() }
        val where = "Login page: ${LoginPage.plain(url)}, missing ${missing.ifEmpty { "nothing" }}"
        if (where != seen) glassenger.note(where)
        seen = where
        if (missing.isNotEmpty() || !LoginPage.hasArrived(url)) return
        complete(cookies)
    }

    private fun complete(cookies: Map<String, String>) = completeRaw(
        cookies.getValue("c_user"),
        Json.encodeToString(MapSerializer(String.serializer(), String.serializer()), cookies),
    )

    private fun completeRaw(userId: String, cookiesJson: String) {
        if (done) return
        done = true
        page?.stopLoading()
        glassenger.accounts.login(userId, cookiesJson, intent.getBooleanExtra(ADDING, false))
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

@androidx.compose.runtime.Composable
private fun TopAction(label: String, onClick: () -> Unit) = Box(
    Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 12.dp),
    Alignment.Center,
) { Text(label, style = Type.subheadStrong, color = LocalPalette.current.control) }
