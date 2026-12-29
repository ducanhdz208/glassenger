package io.github.ducanhdz208.orbit.call

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.data.Secret
import io.github.ducanhdz208.orbit.engine.Engine
import org.json.JSONObject

/** Whatever carries a call: the page of Facebook, or something made up for pictures. */
interface CallCarrier {
    /** From here on it is laid out below the screen, and tells what it sees. */
    fun show(under: ViewGroup, onRead: (CallPage.Reading) -> Unit, onOver: (String) -> Unit)
    /** The call was taken, or is one's own: from now on the page may hear the microphone. */
    fun answer()
    fun refuse(done: () -> Unit)
    fun camera(allowed: Boolean)
    fun flip()
    /** How much at the top and at the bottom Orbit draws over, in dp. */
    fun edges(top: Int, bottom: Int)
    fun tap(what: CallPage.Tap)
    fun stop()
    fun close(then: () -> Unit)
}

/** The one call of this process. */
object Carriers {
    var current: CallCarrier? = null
        private set
    var taken = false

    fun open(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean): CallCarrier? {
        current?.let { return it }
        return makeCarrier(context.applicationContext, account, self, peer, incoming, video).also { current = it }
    }

    fun close(then: () -> Unit) {
        val gone = current ?: return then()
        current = null
        taken = false
        gone.close(then)
    }
}

/**
 * The browser that carries one call, in the process of calls only. Nobody sees its page, apart from the pictures of a video
 * call. The login is put into it for the call and taken out again. What else the page keeps stays, because it is a device of
 * its own in encrypted calls, and a new one for each call would soon be refused.
 */
@SuppressLint("SetJavaScriptEnabled")
class CallBrowser private constructor(private val context: Context, account: String, private val self: String, private val peer: String, private val incoming: Boolean, private val video: Boolean) : CallCarrier {
    private val main = Handler(Looper.getMainLooper())
    private var call: WebView? = null
    private var rang: WebView? = null
    private var ear: WebView? = null
    private var place: ViewGroup? = null
    private var onRead: (CallPage.Reading) -> Unit = {}
    private var onOver: ((String) -> Unit)? = null
    private var failed: String? = null
    private var declined: (() -> Unit)? = null
    private var phase = CallPage.Phase.OPENING
    private var answered = false
    private var accepted = false
    private var started = false
    private var closed = false
    private var camera = false
    private var since = SystemClock.elapsedRealtime()
    private val nonce = CallPage.newNonce()
    private var jsErrorAt = ""
    private val pictures = context.resources.openRawResource(R.raw.call_video).use { it.readBytes().decodeToString() }

    init {
        val login = Secret(context, "login$account").read()
        main.post { if (!closed) if (login == null || !CallPage.isAccount(peer)) fail("The call could not be started") else load(login) }
    }

    override fun show(under: ViewGroup, onRead: (CallPage.Reading) -> Unit, onOver: (String) -> Unit) {
        place = under
        this.onRead = onRead
        this.onOver = onOver
        listOfNotNull(rang, call).forEach(::put)
        failed?.let(onOver)
    }

    override fun answer() {
        answered = true
        since = SystemClock.elapsedRealtime()
    }

    override fun refuse(done: () -> Unit) {
        if (answered || declined != null) return
        declined = done
        if (failed != null) done() else main.postDelayed(done, DECLINING)
    }

    override fun camera(allowed: Boolean) {
        camera = allowed
        run("window.orbitVideo&&orbitVideo.allow($allowed)")
    }

    override fun flip() = run("window.orbitVideo&&orbitVideo.flip()")
    override fun edges(top: Int, bottom: Int) = run("window.orbitVideo&&orbitVideo.edges($top,$bottom)")
    override fun tap(what: CallPage.Tap) = run(CallPage.tap(what))

    private fun run(script: String) {
        call?.evaluateJavascript(script, null)
    }

    /** The page may still have to say so to the other side, but starts nothing any more. */
    override fun stop() {
        main.removeCallbacks(look)
        if (phase == CallPage.Phase.OPENING) call?.loadUrl("about:blank") else tap(CallPage.Tap.END)
        phase = CallPage.Phase.ENDED
    }

    override fun close(then: () -> Unit) {
        if (closed) return
        closed = true
        onOver = null
        main.removeCallbacksAndMessages(null)
        for (window in listOfNotNull(call, rang, ear)) {
            (window.parent as? ViewGroup)?.removeView(window)
            window.destroy()
        }
        CookieManager.getInstance().run {
            removeAllCookies {
                flush()
                then()
            }
        }
    }

    private fun note(words: String) = CallReceiver.note(context, words)

    private fun fail(why: String) {
        if (closed || failed != null) return
        note("$why, while ${phase.name.lowercase()}, on ${at(call ?: rang)}")
        failed = why
        main.removeCallbacks(look)
        declined?.let {
            main.removeCallbacks(it)
            it()
            return
        }
        onOver?.invoke(why)
    }

    private fun load(login: String) {
        val first = window()
        if (incoming) {
            rang = first
            ear = window()
        } else call = first
        put(first)
        val cookies = JSONObject(login).run { keys().asSequence().map { it to getString(it) }.toList() }
        val jar = CookieManager.getInstance().apply { setAcceptCookie(true) }
        val hosts = listOf(CallPage.HOME, "https://web.facebook.com/")
        var left = cookies.size * hosts.size
        if (left == 0) return fail("The call could not be started")
        for (host in hosts) for ((name, value) in cookies) jar.setCookie(host, "$name=$value; Domain=.facebook.com; Path=/; Secure") {
            if (--left > 0 || closed) return@setCookie
            jar.flush()
            if (incoming) {
                ear?.loadDataWithBaseURL(CallPage.HOME, CallPage.listens(self, peer), "text/html", "utf-8", null)
                first.loadUrl(CallPage.rings(peer))
            } else first.loadDataWithBaseURL(CallPage.HOME, CallPage.begins(peer, video, nonce = nonce), "text/html", "utf-8", null)
        }
        main.postDelayed(look, LOOKING)
    }

    private fun window(): WebView = WebView(context).apply {
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS // Orbit's own screen says it all
        setBackgroundColor(android.graphics.Color.BLACK)
        settings.run {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = false
            // Match the Go engine's exact browser identity so Facebook never treats the call session as a different browser.
            userAgentString = Engine.browser()
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = incoming
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = Client()
        webChromeClient = Chrome()
    }

    private fun put(window: WebView) {
        (window.parent as? ViewGroup)?.removeView(window)
        val under = place
        if (under != null) return under.addView(window, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val screen = context.resources.displayMetrics // a page without a size is slowed down
        window.measure(View.MeasureSpec.makeMeasureSpec(screen.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(screen.heightPixels, View.MeasureSpec.EXACTLY))
        window.layout(0, 0, screen.widthPixels, screen.heightPixels)
    }

    private inner class Chrome : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) {
            val given = if (!answered || !isFacebook(request.origin)) emptyList() else request.resources.filter {
                it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || camera && it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
            }
            if (given.isEmpty()) request.deny() else request.grant(given.toTypedArray())
        }

        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        /** The page that rang opens the call's, once. */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (view !== rang || call != null || !accepted || declined != null || closed) return false
            val opened = window()
            call = opened
            put(opened)
            since = SystemClock.elapsedRealtime()
            (resultMsg.obj as WebView.WebViewTransport).webView = opened
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (window === call) fail("Call ended")
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                val where = at(call ?: rang)
                if (where != jsErrorAt) {
                    jsErrorAt = where
                    val kind = consoleMessage.message().orEmpty().substringBefore(':').filter { it.isLetter() || it == ' ' }.trim().take(32)
                    note("js error ($kind) on $where")
                }
            }
            return false
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = !isFacebook(request.url)

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (!incoming && view === call) view.evaluateJavascript(CallPage.seedE2ee(nonce), null)
            if (view === call) watch()
            if (view === rang) view.evaluateJavascript(CallPage.HEARS, null)
            val path = url?.let(Uri::parse)?.path.orEmpty()
            note("${if (view === call) "the call's page" else if (view === rang) "the page that rings" else "the page that listens"} opens ${at(view)}")
            if (path.startsWith("/login") || path.startsWith("/checkpoint") || path.startsWith("/two_")) fail(CHECK)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) fail("No connection")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            fail("Call ended")
            return true
        }
    }

    /** Reads the page a few times a second for as long as the call lasts. */
    private val look = object : Runnable {
        override fun run() {
            if (closed || failed != null) return
            ear?.evaluateJavascript(CallPage.HEARD) { heard ->
                val ring = CallPage.handOn(heard)
                if (closed || ear == null || ring == null) return@evaluateJavascript
                rang?.evaluateJavascript(ring, null)
                note("the ring was heard and handed on")
                deafen()
            }
            val window = call ?: rang
            if (window === call) watch()
            if (window === call || (answered || declined != null) && !accepted) window?.evaluateJavascript(CallPage.LOOK) { json ->
                if (!closed && phase != CallPage.Phase.ENDED) seen(window, CallPage.read(json, phase))
            }
            val waited = if (answered) SystemClock.elapsedRealtime() - since else 0
            // The one who called may be gone before this side came in.
            if (phase == CallPage.Phase.OPENING && waited > OPENING || incoming && phase == CallPage.Phase.CALLING && waited > JOINING) {
                tap(CallPage.Tap.END)
                return fail("Could not connect")
            }
            main.postDelayed(this, LOOKING)
        }
    }

    private fun seen(window: WebView, now: CallPage.Reading) {
        if (now.login) return fail(CHECK)
        if (window !== call) {
            if (!now.rings || accepted) return
            accepted = true
            note("it rings on the page")
            deafen()
            rang?.evaluateJavascript(CallPage.tap(if (declined == null) CallPage.Tap.ACCEPT else CallPage.Tap.DECLINE), null)
            declined?.let {
                main.removeCallbacks(it)
                main.postDelayed(it, SAYING)
            }
            return
        }
        if (now.start && !started) {
            started = true
            note("starts")
            tap(CallPage.Tap.START) // the tap on Orbit's own button was that
        }
        if (now.phase != phase) note("${phase.name.lowercase()} → ${now.phase.name.lowercase()}")
        phase = now.phase
        onRead(now)
    }

    /** Once in every page, however often it is run. */
    private fun watch() {
        val window = call ?: return
        window.evaluateJavascript(CallPage.WATCH, null)
        window.evaluateJavascript("!!window.orbitVideo") { there ->
            if (!closed && there != "true") window.evaluateJavascript("$pictures;window.orbitVideo&&orbitVideo.allow($camera)", null)
        }
    }

    /** Where a page is, without the numbers of people and calls. */
    private fun at(window: WebView?): String = window?.url?.let(Uri::parse)?.path.orEmpty().replace(Regex("[0-9]+"), "0").take(60).ifEmpty { "nothing" }

    private fun deafen() {
        ear?.destroy()
        ear = null
    }

    private fun isFacebook(address: Uri): Boolean = address.scheme == "https" && CallPage.isAllowedHost(address.host.orEmpty())

    companion object {
        private const val LOOKING = 400L
        private const val OPENING = 60_000L
        private const val JOINING = 30_000L
        private const val DECLINING = 25_000L
        private const val SAYING = 1_200L

        private const val CHECK = "Facebook wants you to log in again"

        const val PROCESS = ":call"

        fun isHere(): Boolean = Application.getProcessName().endsWith(PROCESS)

        /** The folders in which the browser keeps what belongs to calls of an account. */
        fun folder(account: String) = "call$account"

        fun open(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean): CallBrowser {
            // Once per process, and the process ends with the call.
            runCatching { WebView.setDataDirectorySuffix(folder(account)) }
            return CallBrowser(context, account, self, peer, incoming, video)
        }
    }
}
