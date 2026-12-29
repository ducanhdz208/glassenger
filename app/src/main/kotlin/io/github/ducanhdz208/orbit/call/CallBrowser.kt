package io.github.ducanhdz208.orbit.call

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
    private val main = Handler(Looper.getMainLooper())
    private var over = false
    var current: CallCarrier? = null
        private set
    var taken = false

    fun open(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean): CallCarrier? {
        // The last call may still be saying goodbye. The next one has the process to itself then.
        if (over) {
            main.removeCallbacksAndMessages(null)
            close {}
        }
        current?.let { return it }
        return runCatching { makeCarrier(context.applicationContext, account, self, peer, incoming, video) }.getOrNull()?.also { current = it }
    }

    fun close(then: () -> Unit) {
        over = false
        taken = false
        val gone = current ?: return then()
        current = null
        gone.close(then)
    }

    /** The call is over. Its page says goodbye, and then the process with everything in it goes. */
    fun leave(app: Context) {
        over = true
        main.postDelayed({
            close {
                if (current != null || CallActivity.current != null) return@close
                CallService.end(app)
                Process.killProcess(Process.myPid())
            }
        }, 1_200)
    }
}

/**
 * The browser that carries one call, in the process of calls only. Nobody sees its page, apart from the pictures of a video
 * call. The login is put into it for the call and taken out again. What else the page keeps stays, because it is a device of
 * its own in encrypted calls, and a new one for each call would soon be refused.
 */
@SuppressLint("SetJavaScriptEnabled")
class CallBrowser private constructor(
    private val context: Context, account: String, private val self: String, private val peer: String, private val incoming: Boolean, private val video: Boolean, private val stand: String?,
) : CallCarrier {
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
    private var begun = false
    private var closed = false
    private var opener = Opener(SystemClock.elapsedRealtime(), clears = !incoming)
    private var told = 0 // how often the log heard what the page looks like
    private val mishaps = HashSet<String>()
    private var camera = false
    private var since = SystemClock.elapsedRealtime()
    private val nonce = CallPage.newNonce()
    private val pictures = script(R.raw.call_video)
    private val eyes = CallPage.WORDS + script(R.raw.call_page)

    private fun script(id: Int) = context.resources.openRawResource(id).use { it.readBytes().decodeToString() }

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
        opener = Opener(since, clears = !incoming)
    }

    override fun refuse(done: () -> Unit) {
        if (answered || declined != null) return
        declined = done
        opener = Opener(SystemClock.elapsedRealtime(), clears = false)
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
        val was = phase
        phase = CallPage.Phase.ENDED
        val window = call ?: return
        if (was == CallPage.Phase.ENDED) return
        // It may ring over there already, although nothing here said so.
        if (was != CallPage.Phase.OPENING || opener.pressed > 0) tap(CallPage.Tap.END)
        if (was == CallPage.Phase.OPENING) main.postDelayed({ if (!closed) window.loadUrl("about:blank") }, if (opener.pressed > 0) SAYING / 2 else 0)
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
        if (phase == CallPage.Phase.OPENING) note(CallPage.tells(sight))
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
            if (stand == null) ear = window()
        } else call = first
        put(first)
        note("the browser is ${WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')} and says ${Regex("Chrome/([0-9]+)").find(first.settings.userAgentString)?.groupValues?.get(1)}")
        main.postDelayed(look, LOOKING)
        if (stand != null) {
            begun = true
            return first.loadDataWithBaseURL(CallPage.HOME, stand, "text/html", "utf-8", null)
        }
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
            } else {
                // First the note at the other address, where Facebook may lead the call. Made only once the page is there, it could come too late.
                first.loadDataWithBaseURL(CallPage.WEB, CallPage.seeds(nonce), "text/html", "utf-8", null)
                main.postDelayed(::begin, SEEDING)
            }
        }
    }

    /** Goes on to the call, once. */
    private fun begin() {
        if (begun || closed || phase == CallPage.Phase.ENDED) return
        begun = true
        call?.loadDataWithBaseURL(CallPage.HOME, CallPage.begins(peer, video, nonce = nonce), "text/html", "utf-8", null)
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
            val asked = request.resources.map { if (it == PermissionRequest.RESOURCE_AUDIO_CAPTURE) "the microphone" else if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) "the camera" else "something else" }
            note("the page wants ${asked.joinToString(" and ")}, given: ${given.size} of ${asked.size}" + if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "" else ", Orbit itself has no microphone")
        }

        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        /** The page that rang opens the call's, once. */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (view !== rang || call != null || opener.pressed == 0 || declined != null || closed || failed != null || phase == CallPage.Phase.ENDED) return false
            val opened = window()
            call = opened
            put(opened)
            since = SystemClock.elapsedRealtime()
            opener = Opener(since, clears = true)
            told = 0
            (resultMsg.obj as WebView.WebViewTransport).webView = opened
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (window === call) fail("Call ended")
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            if (consoleMessage.messageLevel() != ConsoleMessage.MessageLevel.ERROR || phase == CallPage.Phase.ENDED) return false
            val kind = CallPage.mishap(consoleMessage.message().orEmpty()) ?: "of a kind not known"
            if (mishaps.size < 8 && mishaps.add(kind)) note("the page complains: $kind")
            return false
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (isFacebook(request.url)) return false
            if (request.isForMainFrame) note("the page wants to go elsewhere, by ${request.url.scheme.takeIf { it in listOf("https", "http", "intent", "market", "fb-messenger", "fb") } ?: "something else"}")
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (closed || phase == CallPage.Phase.ENDED) return
            if (!incoming && view === call && url?.let(Uri::parse)?.let(::isFacebook) == true) view.evaluateJavascript(CallPage.seedE2ee(nonce), null)
            if (view === rang) view.evaluateJavascript(CallPage.HEARS, null)
            if (view !== ear) view.evaluateJavascript(eyes, null)
            if (view === call) watch(view)
            if (view === call && !begun) return
            val path = url?.let(Uri::parse)?.path.orEmpty()
            note("${if (view === call) "the call's page" else if (view === rang) "the page that rings" else "the page that listens"} opens ${at(view)}")
            if (path.startsWith("/login") || path.startsWith("/checkpoint") || path.startsWith("/two_")) fail(CHECK)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (view === call && !incoming && !begun) begin()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, answer: WebResourceResponse) {
            if (!request.isForMainFrame) return
            note("the page answers ${answer.statusCode}")
            if (answer.statusCode >= 500) fail("Facebook's call page did not open")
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
            if (window != null) watch(window)
            if (window === call || answered || declined != null) window?.evaluateJavascript(CallPage.LOOK) { json ->
                if (!closed && failed == null && phase != CallPage.Phase.ENDED && window === (call ?: rang)) seen(window, CallPage.read(json, phase))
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

    private var sight = CallPage.Sight()

    private fun seen(window: WebView, now: CallPage.Reading) {
        if (now.login) return fail(CHECK)
        sight = now.sight
        if (now.phase != phase) note("${phase.name.lowercase()} → ${now.phase.name.lowercase()}")
        if (window === call) {
            phase = now.phase
            onRead(now)
            if (phase != CallPage.Phase.OPENING || !answered) return
        }
        press(window)
        val waited = SystemClock.elapsedRealtime() - since
        if (answered && told < TELLING.size && waited > TELLING[told]) {
            told++
            note("after ${waited / 1000} s, pressed ${opener.pressed} times, ${CallPage.tells(sight)}")
        }
    }

    /** Works the one button on which the call depends: to begin it, or in the page that rings, to take it or not. */
    private fun press(window: WebView) {
        val what = if (window === call) CallPage.Tap.START else if (declined == null) CallPage.Tap.ACCEPT else CallPage.Tap.DECLINE
        // The door that was read is the one to accept. That to decline is beside it.
        val move = opener.next(if (what == CallPage.Tap.DECLINE) sight.copy(door = sight.door?.copy(free = false)) else sight, SystemClock.elapsedRealtime())
        when (move) {
            Opener.Move.WAIT -> return
            Opener.Move.GIVE_UP -> return if (declined != null) Unit else fail(if (window === call) opener.why(sight) else "Could not connect")
            Opener.Move.CLEAR -> {
                note("puts a question away")
                window.evaluateJavascript(CallPage.CLEAR, null)
                return
            }
            else -> Unit
        }
        val finger = move == Opener.Move.FINGER && window.isAttachedToWindow && window.width > 0
        note("presses ${what.key}${if (finger) " by finger" else ""}${if (opener.pressed > 1) ", ${opener.pressed}. time" else ""}")
        if (finger) sight.door?.let { touch(window, it) } else window.evaluateJavascript(CallPage.tap(what), null)
        if (opener.pressed > 1) return
        if (window === rang) deafen()
        declined?.let {
            main.removeCallbacks(it)
            main.postDelayed(it, SAYING)
        }
    }

    /** A real touch, which a page can tell from the click of a script. */
    private fun touch(window: WebView, door: CallPage.Door) {
        val begins = SystemClock.uptimeMillis()
        fun send(what: Int, after: Long) = main.postDelayed({
            if (closed || phase == CallPage.Phase.ENDED) return@postDelayed
            val event = MotionEvent.obtain(begins, begins + after, what, door.x * window.width, door.y * window.width, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            window.dispatchTouchEvent(event)
            event.recycle()
        }, after)
        send(MotionEvent.ACTION_DOWN, 0)
        send(MotionEvent.ACTION_UP, 70)
    }

    /** Once in every page, however often it is run. */
    private fun watch(window: WebView) {
        window.evaluateJavascript("(window.orbitPage?1:0)+(window.orbitVideo?2:0)") { there ->
            if (closed) return@evaluateJavascript
            val has = there?.toIntOrNull() ?: return@evaluateJavascript
            if (has and 1 == 0) window.evaluateJavascript(eyes, null)
            if (has and 2 == 0 && window === call) window.evaluateJavascript("$pictures;window.orbitVideo&&orbitVideo.allow($camera)", null)
        }
    }

    /** Where a page is, without the numbers of people and calls. */
    private fun at(window: WebView?): String {
        val url = window?.url?.let(Uri::parse) ?: return "nothing"
        return (CallPage.place(url.host.orEmpty()) + " " + url.path.orEmpty().replace(Regex("[0-9]+"), "0").take(60)).trim().ifEmpty { "nothing" }
    }

    private fun deafen() {
        ear?.destroy()
        ear = null
    }

    private fun isFacebook(address: Uri): Boolean = address.scheme == "https" && CallPage.isAllowedHost(address.host.orEmpty())

    companion object {
        private const val LOOKING = 400L
        private const val OPENING = 75_000L // Opener gives up long before
        private const val SEEDING = 1_500L
        private val TELLING = longArrayOf(5_000, 14_000)
        private const val JOINING = 30_000L
        private const val DECLINING = 25_000L
        private const val SAYING = 1_200L

        private const val CHECK = "Facebook wants you to log in again"

        const val PROCESS = ":call"

        fun isHere(): Boolean = Application.getProcessName().endsWith(PROCESS)

        private var used: String? = null

        /** The folders in which the browser keeps what belongs to calls of an account. */
        fun folder(account: String) = "call$account"

        /** [stand] is a page that stands in for Facebook's, for trying out how this gets along with one. */
        fun open(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean, stand: String? = null): CallBrowser {
            // Once per process, which ends with the call or goes on with the next one of the same account.
            if (used != account) runCatching { WebView.setDataDirectorySuffix(folder(account)) }.onSuccess { used = account }
            check(used == account) { "This process belongs to another account" }
            return CallBrowser(context, account, self, peer, incoming, video, stand)
        }
    }
}
