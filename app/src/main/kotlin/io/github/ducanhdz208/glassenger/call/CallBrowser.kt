package io.github.ducanhdz208.glassenger.call

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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
import android.webkit.JavascriptInterface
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
import androidx.annotation.Keep
import androidx.webkit.ScriptHandler
import androidx.webkit.Profile
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.ducanhdz208.glassenger.BuildConfig
import io.github.ducanhdz208.glassenger.R
import io.github.ducanhdz208.glassenger.data.Secret
import io.github.ducanhdz208.glassenger.engine.Engine
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * A page that can go on as if somebody saw it. The browser tells a page when its window goes away, and from then on the camera gives it no more
 * pictures and its clocks go slowly: whoever is on the other end sees nothing.
 */
private class Sleepless(context: Context) : WebView(context) {
    var awake = false
        set(on) {
            if (field == on) return
            field = on
            if (isAttachedToWindow) super.onWindowVisibilityChanged(if (on) VISIBLE else windowVisibility)
        }

    override fun onWindowVisibilityChanged(visibility: Int) = super.onWindowVisibilityChanged(if (awake) VISIBLE else visibility)
}

/** Through this the page says that something about it has changed, and nothing else: whoever uses it can do no harm. */
@Keep
private class Stirring(private val tell: () -> Unit) {
    @Keep
    @JavascriptInterface
    fun stir() = tell()
}

/**
 * The browser that carries one call, in the process of calls only. Nobody sees its page, apart from the pictures of a video
 * call. The login is put into it for the call and taken out again. What else the page keeps stays, because it is a device of
 * its own in encrypted calls, and a new one for each call would soon be refused.
 */
@SuppressLint("SetJavaScriptEnabled")
class CallBrowser private constructor(
    private val context: Context, private val account: String, private val self: String, private val peer: String, private val incoming: Boolean, private val video: Boolean, private val room: Room?, private val stand: ((chat: Boolean) -> String)?,
) : CallCarrier {
    private val main = Handler(Looper.getMainLooper())
    private var call: Sleepless? = null
    private var rang: WebView? = null
    private var ear: WebView? = null
    private var place: ViewGroup? = null
    private var onRead: (CallPage.Reading) -> Unit = {}
    private var onOver: ((String) -> Unit)? = null
    private var failed: String? = null
    private var ring: String? = null // what was heard
    private var handed = false // the page that rings has it
    private var came = false // the page itself is there, and not only what leads to it
    private var sent = 0L // when it was asked for last
    private var offline = false // it is waited for, and the person knows
    private var patience: Patience? = null // since somebody has called
    private var hearing: (() -> Unit)? = null // ends listening for a network
    private var refused = false // Facebook answered with a no
    private var reopened = false
    private var waits = false // before it is opened again
    private var broken = false // the phone ended the browser behind the page
    private var declined: (() -> Unit)? = null
    private var settled = false
    private var parting: (() -> Unit)? = null // waits until the no is told
    private val settling = Runnable { settle() }
    private var phase = CallPage.Phase.OPENING
    private var answered = false
    private var begun = false
    private var closed = false
    private val ways = context.getSharedPreferences("calls", Context.MODE_PRIVATE)
    private val luck = ways.getInt(ROOMS, 0)
    private var straight = incoming && room != null && Shortcut.worth(luck) // [call] is opened by its room, and [rang] stands by: see [Shortcut]
    private val shortcut = Shortcut()
    private var hold: ScriptHandler? = null // keeps the page of a room from getting in by itself
    private var asks = 0L // since when the page beside the room asks whether to take the call, or 0
    private var peeked = 0L
    private var leaving: WebView? = null // the page of a room that led nowhere, for a moment
    private var opener = opener(clears = !incoming, again = true)
    private var dials = !incoming && ways.getBoolean(DIALS, false) // Messenger's own page makes the call: whatever got through last time comes first
    private var returned = false // Messenger's own page was asked, and could not
    private var moaned = 0L // when the page last complained of something that matters
    private var sung = false // the page's own ringing was handed over
    private val pulse = Pulse(incoming)
    private var told = 0 // how often the log heard what the page looks like
    private val mishaps = HashSet<String>()
    private var camera = false
    private var awake = false
    private var part = 0f
    private var since = SystemClock.elapsedRealtime()
    private val opened = since
    private var tapped = 0L // when somebody called, answered or declined
    private var ready = 0L // since when the button is there, seen before anybody called or answered
    private var vanished = 0L // since when the question of the ring is gone again
    private var said = 0L // when the page was told to end the call
    private var fed = false // the login is in the browser
    private var seeded = chat // the note at the other address is made
    private val asking = ArrayList<PermissionRequest>() // what the page asked for before that
    private val nonce = CallPage.newNonce()
    private val pictures = script(R.raw.call_video)
    private val eyes = CallPage.WORDS + script(R.raw.call_page)

    /** Messenger's own page is there first, and opens that of the call itself. */
    private val chat get() = incoming && !straight || dials

    /** The page of a room is given up sooner than any other, because there is another way, and not opened twice. */
    private fun opener(clears: Boolean, again: Boolean = false, seen: Long = 0) =
        Opener(SystemClock.elapsedRealtime(), clears || straight, again && !straight, seen, if (incoming && !straight) Opener.MOST else CALLS)

    private fun script(id: Int) = context.resources.openRawResource(id).use { it.readBytes().decodeToString() }

    override val spent get() = closed || failed != null || declined != null || phase == CallPage.Phase.ENDED
    override val reached get() = phase != CallPage.Phase.OPENING || opener.pressed > 0

    /** The login is unlocked while the browser starts. Either can take a while, the browser above all the [first] time: then the screen of the call is drawn before it. */
    private fun start(first: Boolean) {
        val prepares = { if (!closed && phase != CallPage.Phase.ENDED) runCatching(::prepare).onFailure(::unstarted) }
        if (first) main.post { prepares() } else prepares()
        thread(name = "login") {
            val login = login(account)
            main.post { enter(login) }
        }
    }

    /** The other process may be writing it at this very moment, so it is read more than once. */
    private fun login(account: String): String? {
        repeat(5) {
            runCatching { Secret(context, "login$account").read() }.getOrNull()?.let { login -> return login }
            Thread.sleep(120)
        }
        return null
    }

    private fun enter(login: String?) {
        if (closed || failed != null || phase == CallPage.Phase.ENDED) return
        if (login == null || !CallPage.isAccount(peer)) {
            if (login == null) note("the login could not be read")
            return fail(CallPage.UNSTARTED)
        }
        runCatching { load(login) }.onFailure(::unstarted)
    }

    /** A phone that is just getting a new browser has none for a moment. */
    private fun unstarted(problem: Throwable) {
        note("the browser did not start, ${problem.javaClass.simpleName}")
        fail(CallPage.UNSTARTED)
    }

    private var onTune: (ByteArray) -> Unit = {}
    override fun tune(take: (ByteArray) -> Unit) { onTune = take }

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
        tapped = since
        opener = opener(clears = !incoming, again = !reopened || !incoming && !came, seen = ready)
        if (!incoming) {
            patience = Patience(since)
            if (!came) hearNetwork()
        }
        if (since - opened > 100) note("${if (incoming) "answered" else "called"}, the page began ${seconds(opened)} before" + if (ready > 0) " and is ready" else "")
        asking.forEach(::give)
        asking.clear()
        if (straight) {
            hold?.remove()
            run(CallPage.GO)
            begin()
        }
        film()
        if (begun) hurry()
    }

    /** Somebody has decided. Where the button was there at the last look, it is pressed without another one: its answer would wait behind the new screen. */
    private fun hurry() {
        if (ready > 0) (call ?: rang)?.let(::press)
        look.run()
    }

    private fun seconds(from: Long) = "%.1f s".format(java.util.Locale.ROOT, (SystemClock.elapsedRealtime() - from) / 1000f)

    /** For the log: how long somebody has waited by now. */
    private fun waited() = if (tapped > 0) ", ${seconds(tapped)} after the tap" else ""

    override fun refuse(done: () -> Unit) {
        if (answered || declined != null) return
        turn(null) // the other page has the button for that
        declined = done
        tapped = SystemClock.elapsedRealtime()
        opener = opener(clears = false, seen = ready)
        note("declined, the page began ${seconds(opened)} before" + if (ready > 0) " and has the question" else "")
        if (failed != null) return settle()
        main.postDelayed(settling, DECLINING)
        if (begun) hurry()
    }

    /** Tells whoever declined that the line is no longer needed, once. */
    private fun settle() {
        main.removeCallbacks(settling)
        if (settled) return
        settled = true
        declined?.invoke()
        parting?.invoke()
        parting = null
    }

    override fun camera(allowed: Boolean) {
        camera = allowed
        run("window.glassengerVideo&&glassengerVideo.allow($allowed)")
    }

    /** Opens the camera while the page of a video call still loads. Not in the pages before it, with which it would go off again. */
    private fun film() {
        if (video && camera && answered && begun && phase == CallPage.Phase.OPENING && (stand != null || call?.url?.let(Uri::parse)?.path.orEmpty().startsWith("/groupcall"))) run("window.glassengerVideo&&glassengerVideo.ahead()")
    }

    override fun flip() = run("window.glassengerVideo&&glassengerVideo.flip()")
    override fun edges(top: Int, bottom: Int) = run("window.glassengerVideo&&glassengerVideo.edges($top,$bottom)")
    override fun tap(what: CallPage.Tap) = run(CallPage.tap(what))

    private var deaf = false
    override fun deafen(on: Boolean) {
        deaf = on
        for (window in listOfNotNull(call, rang, ear, leaving)) hush(window)
    }

    /** By the browser, so that the page knows nothing of it. A browser that can't do this goes on playing. */
    private fun hush(window: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(window, deaf)
    }

    override fun part(part: Float) {
        this.part = part
        run("window.glassengerVideo&&glassengerVideo.part($part)")
    }

    override fun awake(on: Boolean) {
        awake = on
        call?.awake = on
    }

    private fun run(script: String) {
        call?.evaluateJavascript(script, null)
    }

    /** The page may still have to say so to the other side, but starts nothing any more. */
    override fun stop() {
        deafToNetwork()
        main.removeCallbacks(look)
        val was = phase
        phase = CallPage.Phase.ENDED
        val window = call ?: return
        if (was == CallPage.Phase.ENDED) return
        // It may ring over there already, although nothing here said so.
        val rings = was != CallPage.Phase.OPENING || opener.pressed > 0
        if (rings) {
            said = SystemClock.elapsedRealtime()
            end(window)
        }
        if (was == CallPage.Phase.OPENING) main.postDelayed({ if (!closed) window.loadUrl("about:blank") }, if (rings) ENDING else 0)
    }

    /** Presses the page's own button to hang up. Right after the start it is not there yet, and is waited for as long as the page may stay. */
    private fun end(window: WebView) {
        if (closed) return
        window.evaluateJavascript(CallPage.tap(CallPage.Tap.END)) { found ->
            if (found != "true" && SystemClock.elapsedRealtime() - said < ENDING) main.postDelayed({ end(window) }, WAITING)
        }
    }

    override fun goodbye(longest: Long, then: () -> Unit) {
        if (closed) return then()
        if (declined != null && !settled && longest > 0) {
            parting = then
            main.postDelayed(settling, longest)
            return
        }
        stop()
        val left = if (said == 0L) 0 else said + SAYING - SystemClock.elapsedRealtime()
        if (left > 0) main.postDelayed(then, left) else then()
    }

    override fun close(last: Boolean) {
        if (closed) return
        closed = true
        onOver = null
        deafToNetwork()
        main.removeCallbacksAndMessages(null)
        asking.forEach { runCatching { it.deny() } }
        asking.clear()
        parting = null
        settle() // the service that rings would wait for ever
        for (window in listOfNotNull(call, rang, ear, leaving)) {
            (window.parent as? ViewGroup)?.removeView(window)
            window.destroy()
        }
        // The next call has the same jar.
        if (last) {
            // The process stays until this is done, or the login would be left on the phone.
            Carriers.wipes.begins(SystemClock.elapsedRealtime())
            runCatching { CookieManager.getInstance().run { removeAllCookies { flush(); Carriers.wipes.done() } } }.onFailure { Carriers.wipes.done() }
        }
    }

    private fun note(words: String) = CallReceiver.note(context, words)

    private fun fail(why: String) {
        if (closed || failed != null || fed && why != CallPage.CHECK && turn("$why, while ${phase.name.lowercase()}")) return
        // Facebook's own no is said as that, so that nobody is offered to try again.
        val said = if (refused && phase == CallPage.Phase.OPENING && why != CallPage.CHECK) CallPage.REFUSED else why
        note("$why, while ${phase.name.lowercase()}, on ${at(call ?: rang)}" + if (said == why) "" else ", after a refusal")
        if (phase == CallPage.Phase.OPENING) note(CallPage.tells(sight))
        failed = said
        deafToNetwork()
        if (phase == CallPage.Phase.OPENING) remember(false)
        main.removeCallbacks(look)
        if (declined != null) settle() else onOver?.invoke(said)
    }

    /** Whatever needs no login yet. The first browser of a process takes a while to be made. */
    private fun prepare() {
        val first = window()
        if (stand == null) greet(first)
        if (chat) {
            rang = first
            if (incoming && stand == null) ear = window()
        } else {
            call = first
            if (straight && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) hold = WebViewCompat.addDocumentStartJavaScript(first, CallPage.HOLDS, setOf(CallPage.HOME, CallPage.WEB).map { it.trimEnd('/') }.toSet())
            // First the note at the other address, where Facebook may lead the call. Made only once the page is there, it could come too late.
            first.loadDataWithBaseURL(CallPage.WEB, CallPage.seeds(nonce), "text/html", "utf-8", null)
            main.postDelayed(::sown, SEEDING)
        }
        put(first)
        note("the browser is ${WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')} and says ${Regex("Chrome/([0-9]+)").find(first.settings.userAgentString)?.groupValues?.get(1)}")
    }

    /** Connects to Facebook while the login is still being unlocked. Nothing is asked for yet, and nothing is said of who calls. */
    @androidx.annotation.OptIn(Profile.ExperimentalPreconnect::class)
    private fun greet(window: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) || !WebViewFeature.isFeatureSupported(WebViewFeature.PRECONNECT)) return
        runCatching { WebViewCompat.getProfile(window).run { CallPage.FIRST.forEach(::preconnect) } }.onFailure { note("no connection beforehand, ${it.javaClass.simpleName}") }
    }

    private fun sown() {
        seeded = true
        begin()
    }

    private fun load(login: String) {
        val kept = JSONObject(login).run { keys().asSequence().map { it to getString(it) }.toList() }
        val me = self.takeIf(CallPage::isAccount) ?: kept.firstOrNull { it.first == "c_user" }?.second.orEmpty()
        val cookies = kept.mapNotNull { (name, value) -> CallPage.cookie(name, value) }
        val jar = CookieManager.getInstance().apply { setAcceptCookie(true) }
        val hosts = listOf(CallPage.HOME, CallPage.WEB)
        var left = cookies.size * hosts.size
        if (left == 0) return fail(CallPage.UNSTARTED)
        main.postDelayed(look, LOOKING)
        // Nothing is written out to disk here: the browser has them at once, and they are taken out again after the call.
        for (host in hosts) for (cookie in cookies) jar.setCookie(host, cookie) {
            if (--left > 0 || closed || phase == CallPage.Phase.ENDED) return@setCookie
            fed = true
            val window = rang
            if (straight) {
                begin()
                if (stand == null) hear(me)
                // Where the room has worked before, its page gets the phone to itself at first.
                main.postDelayed(besides, if (luck > 0) BESIDE else 0)
            } else if (window != null) {
                begun = true
                if (stand == null && incoming) hear(me)
                ringAgain(window)
            } else begin()
        }
    }

    private fun hear(me: String) {
        if (!CallPage.isAccount(me)) return deafen()
        (ear ?: window().also { ear = it }).loadDataWithBaseURL(CallPage.HOME, CallPage.listens(me, peer), "text/html", "utf-8", null)
    }

    /** Goes on to the call, once. The page of a room that could get in by itself has to wait until somebody has answered. */
    private fun begin() {
        if (begun || !fed || !seeded || closed || phase == CallPage.Phase.ENDED || straight && hold == null && !answered) return
        begun = true
        val page = stand?.invoke(false) ?: if (straight && room != null) CallPage.joins(peer, video, room, nonce = nonce) else CallPage.begins(peer, video, nonce = nonce)
        came = false
        sent = SystemClock.elapsedRealtime()
        call?.loadDataWithBaseURL(CallPage.HOME, page, "text/html", "utf-8", null)
    }

    private val besides = Runnable { beside() }

    /** Messenger's own page, beside that of the room: it tells the caller that it rings here, can decline, and takes the call where the room does not. */
    private fun beside() {
        main.removeCallbacks(besides)
        if (closed || rang != null) return
        ringAgain(second())
    }

    /** Laid out below the page of the room, which has the pictures. */
    private fun second(): WebView = window(opens = true).also {
        rang = it
        put(it)
    }

    /**
     * Leaves the page of the room for the one that rings beside it, and tells whether that can be done. [why] is what went wrong, or null when
     * somebody only declines, and [counts] whether the room is to blame for it. Never once both have talked, nor when somebody was let in and nothing
     * rings any more: then the call is over.
     */
    private fun turn(why: String?, counts: Boolean = true): Boolean {
        if (!straight || closed || failed != null || phase == CallPage.Phase.TALKING || phase == CallPage.Phase.ENDED) return false
        if (why != null) {
            if (answered && phase == CallPage.Phase.CALLING && !rings) return false
            note("$why, ${CallPage.tells(sight)}, so the call is taken where it rings${waited()}")
            if (answered && counts) lucky(false)
        }
        straight = false
        val left = call ?: return true // nothing is open yet, and what will be is Messenger's own page
        call = null
        hold = null
        phase = CallPage.Phase.OPENING
        sight = CallPage.Sight()
        question = 0
        pages++
        ready = if (rings) asks else 0
        vanished = 0
        begun = fed
        since = SystemClock.elapsedRealtime()
        told = 0
        opener = opener(clears = false, again = true, seen = ready)
        asking.forEach { runCatching { it.deny() } }
        asking.clear()
        if (fed) beside() else if (rang == null) second()
        left.evaluateJavascript(CallPage.HUSHES, null)
        leaving = left
        main.postDelayed({ remove(left) }, PARTING)
        if (answered) onRead(CallPage.Reading(phase))
        main.post(look)
        return true
    }

    private fun remove(window: WebView) {
        if (window === leaving) leaving = null
        (window.parent as? ViewGroup)?.removeView(window)
        window.destroy()
    }

    /** Remembers whether the room led into the call, for the next ones. A new version of Glassenger tries anew. */
    private fun lucky(worked: Boolean) = ways.edit().putInt(ROOMS, Shortcut.next(ways.getInt(ROOMS, 0), worked)).commit()

    /** Somebody has got in by the room, so what stood by is no longer needed. */
    private fun arrived() {
        straight = false
        main.removeCallbacks(besides)
        note("the room led into the call${waited()}")
        lucky(true)
        deafen()
        rang?.let(::remove)
        rang = null
    }

    /** Looks at the page beside that of the room, whether it still asks. */
    private fun peek() {
        val now = SystemClock.elapsedRealtime()
        val window = rang ?: return
        if (now - peeked < LOOKING) return
        peeked = now
        window.evaluateJavascript(CallPage.look(CallPage.Tap.ACCEPT)) { json ->
            if (closed || !straight || window !== rang) return@evaluateJavascript
            val there = CallPage.read(json, phase, ring = true)
            if (!there.known) return@evaluateJavascript watch(window)
            if (there.sight.door?.run { ready && taken } == true) {
                if (asks == 0L) asks = SystemClock.elapsedRealtime()
                vanished = 0
            } else if (asks > 0) lapses(SystemClock.elapsedRealtime()) { asks = 0 }
        }
    }

    /** Whether the page beside that of the room still asks. */
    private val rings get() = asks > 0 && vanished == 0L

    /** Opens the page once more, if that can do no harm, or says that it can't. On its way through a mobile network one page in many gets lost. */
    private fun again(why: String, after: Long = 0): Boolean {
        if (closed || failed != null || declined != null || !opener.mayReopen(reopened, refused, phase)) return false
        reopened = true
        waits = true
        note("$why, so the page is opened again")
        main.postDelayed(reopens, after)
        return true
    }

    private val reopens = Runnable { reopen() }

    private fun reopen() {
        waits = false
        if (closed || failed != null || phase != CallPage.Phase.OPENING) return
        opener = opener(clears = !incoming || call != null, again = patience != null && !came)
        sight = CallPage.Sight()
        ready = 0
        vanished = 0
        val window = call
        if (window == null) rang?.let(::ringAgain) else if (chat) window.reload() else {
            if (broken) {
                (window.parent as? ViewGroup)?.removeView(window)
                window.destroy()
                call = window().also(::put)
            }
            begun = false
            begin()
        }
    }

    /**
     * Not even the page came, for want of a network. Nobody can have been rung, so for a call of one's own it is opened again until it comes, or until
     * that has taken too long.
     */
    private fun holdOut(why: String): Boolean {
        if (incoming || !answered || came || waits || closed || failed != null || !opener.mayReopen(false, refused, phase)) return false
        val pause = patience?.next(SystemClock.elapsedRealtime()) ?: return false
        note("$why, so the page is opened again in $pause ms${waited()}")
        waits = true
        if (hearing == null) hearNetwork() // the browser may have said that the page opens before it said that it does not
        if (!offline) {
            offline = true
            onRead(CallPage.Reading(phase, offline = true))
        }
        main.postDelayed(reopens, pause)
        return true
    }

    /** Hears of a network that comes back or takes the place of another: what was asked for before may never be answered. */
    private fun hearNetwork() {
        val phone = context.getSystemService(ConnectivityManager::class.java) ?: return
        fun leads(about: NetworkCapabilities?) = about?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val air = Air(phone.activeNetwork?.takeIf { leads(phone.getNetworkCapabilities(it)) }?.networkHandle)
        val ear = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, about: NetworkCapabilities) { if (air.changes(network.networkHandle, leads(about))) networkCame() }
            override fun onLost(network: Network) { air.changes(network.networkHandle, false) }
        }
        if (runCatching { phone.registerDefaultNetworkCallback(ear, main) }.isSuccess) hearing = { runCatching { phone.unregisterNetworkCallback(ear) } }
    }

    private fun deafToNetwork() {
        hearing?.invoke()
        hearing = null
    }

    private fun networkCame() {
        if (came || closed || failed != null || !opener.mayReopen(false, refused, phase)) return
        // What is on its way since a moment ago has the new network already, or its login is not even there.
        if (!waits && (sent == 0L || SystemClock.elapsedRealtime() - sent < FRESH)) return
        note("there is a network again, so the page is opened at once${waited()}")
        main.removeCallbacks(reopens)
        waits = true
        main.post(reopens)
    }

    /**
     * Facebook's page of the call is there and does nothing. Messenger's own page makes its calls itself, just as it opens those that somebody
     * answers, so it is asked for this one. Once, and never after a refusal or when somebody's phone may ring already.
     */
    private fun dial(): Boolean {
        if (incoming || dials || returned || waits || refused || opener.joined || sight.why.isNotEmpty() || closed || failed != null || phase != CallPage.Phase.OPENING) return false
        note("the call does not begin, ${CallPage.tells(sight)}, so Messenger's own page is asked to call")
        dials = true
        reopened = true
        waits = true
        main.post {
            waits = false
            if (closed || failed != null || phase != CallPage.Phase.OPENING) return@post
            call?.let {
                (it.parent as? ViewGroup)?.removeView(it)
                it.destroy()
            }
            call = null
            begun = true
            since = SystemClock.elapsedRealtime()
            told = 0
            opener = opener(clears = true, again = true)
            sight = CallPage.Sight()
            rang = window().also(::put).also(::ringAgain)
        }
        return true
    }

    /**
     * Messenger's own page has no button to call, or it does nothing. By now it has loaded the chat though, and a page of a call that did nothing
     * before was seen to work after that. So the first way is tried once more, with the chat left open beneath. After this there is nothing left to try.
     */
    private fun comeBack(): Boolean {
        if (incoming || !dials || returned || waits || refused || call != null || closed || failed != null || phase != CallPage.Phase.OPENING) return false
        note("Messenger's own page does not call, ${CallPage.tells(sight)}, so the page of the call is tried again")
        returned = true
        dials = false
        waits = true
        main.post {
            waits = false
            if (closed || failed != null || phase != CallPage.Phase.OPENING) return@post
            since = SystemClock.elapsedRealtime()
            told = 0
            opener = opener(clears = true)
            sight = CallPage.Sight()
            call = window().also(::put)
            begun = false
            begin()
        }
        return true
    }

    private fun remember(dialed: Boolean) {
        if (!incoming && ways.getBoolean(DIALS, false) != dialed) ways.edit().putBoolean(DIALS, dialed).commit() // the process may be gone in a moment
    }

    /** Opens the page of the chat. */
    private fun ringAgain(window: WebView) {
        if (!incoming) came = false
        sent = SystemClock.elapsedRealtime()
        open(window)
    }

    private fun open(window: WebView) = if (stand != null) window.loadDataWithBaseURL(CallPage.HOME, stand(true), "text/html", "utf-8", null) else window.loadUrl(CallPage.rings(peer))

    /** [opens] is whether it may open the page of a call in a window of its own. */
    private fun window(opens: Boolean = chat) = Sleepless(context).apply {
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS // Glassenger's own screen says it all
        setBackgroundColor(android.graphics.Color.BLACK)
        settings.run {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = false
            blockNetworkImage = true // nobody sees the page, and pictures would only keep its scripts waiting
            // Match the Go engine's exact browser identity so Facebook never treats the call session as a different browser.
            userAgentString = Engine.browser()
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = opens
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = Client()
        webChromeClient = Chrome(this)
        addJavascriptInterface(Stirring(::stirred), "glassengerStir")
    }

    private fun put(window: WebView) {
        (window.parent as? ViewGroup)?.removeView(window)
        if (deaf) hush(window)
        val under = place
        if (under != null) return under.addView(window, if (window === rang) 0 else -1, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val screen = context.resources.displayMetrics // a page without a size is slowed down
        window.measure(View.MeasureSpec.makeMeasureSpec(screen.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(screen.heightPixels, View.MeasureSpec.EXACTLY))
        window.layout(0, 0, screen.widthPixels, screen.heightPixels)
    }

    private fun give(request: PermissionRequest) {
        val from = request.origin
        val given = if (!answered || !CallPage.mayHear(from.scheme, from.host, from.port)) emptyList() else request.resources.filter {
            it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || camera && it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
        }
        if (given.isEmpty()) request.deny() else request.grant(given.toTypedArray())
        val asked = request.resources.map { if (it == PermissionRequest.RESOURCE_AUDIO_CAPTURE) "the microphone" else if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) "the camera" else "something else" }
        note("the page wants ${asked.joinToString(" and ")}, given: ${given.size} of ${asked.size}, asked from ${CallPage.place(from.host.orEmpty())}" + if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "" else ", Glassenger itself has no microphone")
    }

    private inner class Chrome(private val window: WebView) : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) {
            // A page that was opened beforehand hears nothing yet. After a no it would call without the microphone, so it has to wait.
            if (!answered && window === call && isFacebook(request.origin)) asking += request else if (window === call || window === rang) give(request) else request.deny()
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) { asking -= request }

        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        /** The page that rang opens the call's, once. */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (view !== rang || call != null || opener.pressed == 0 || declined != null || closed || failed != null || phase == CallPage.Phase.ENDED) return false
            val opened = window()
            call = opened
            put(opened)
            since = SystemClock.elapsedRealtime()
            opener = opener(clears = true)
            told = 0
            (resultMsg.obj as WebView.WebViewTransport).webView = opened
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (window === call) fail("Call ended")
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
            // Otherwise the browser writes it into the phone's log, word for word. That of the stand-in is read there while calls are tried out.
            val quiet = stand == null && !BuildConfig.DEBUG
            if (consoleMessage.messageLevel() != ConsoleMessage.MessageLevel.ERROR || phase == CallPage.Phase.ENDED) return quiet
            val said = consoleMessage.message().orEmpty()
            val known = CallPage.mishap(said)
            // What a page may not do it complains of all the time.
            if (known?.startsWith("not allowed") != true && isFront(window)) moaned = SystemClock.elapsedRealtime()
            val kind = listOfNotNull(known, CallPage.masked(said).takeIf { known?.startsWith("not allowed") != true && it.length > 1 }).joinToString(": ").ifEmpty { "of a kind not known" }
            if (mishaps.size < 8 && mishaps.add(kind)) note("the page complains: $kind")
            return quiet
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
            if (!chat && view === call && url?.let(Uri::parse)?.let(::isFacebook) == true) view.evaluateJavascript(CallPage.seedE2ee(nonce), null)
            if (view === rang) {
                handed = false
                view.evaluateJavascript(CallPage.HEARS, null)
            }
            if (view !== ear) view.evaluateJavascript(eyes, null)
            if (view === call) watch(view)
            if (view === call && !begun) return
            val path = url?.let(Uri::parse)?.path.orEmpty()
            if (isFront(view) && !waits && (stand != null || path.length > 1)) { // the page that leads to it stands at the bare address
                came = true
                deafToNetwork()
            }
            note("${if (view === call) (if (straight) "the room" else "the call's page") else if (view === rang) "the page that rings" else "the page that listens"} opens ${at(view)}")
            if (view === call && incoming && !straight && path.startsWith("/groupcall")) runCatching { note(CallPage.address(url.orEmpty(), room)) }
            if (isFront(view) && (path.startsWith("/login") || path.startsWith("/checkpoint") || path.startsWith("/two_"))) fail(CallPage.CHECK)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (view === call && !begun) sown()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, answer: WebResourceResponse) {
            if (!request.isForMainFrame || !isFront(view)) return
            note("the page answers ${answer.statusCode}")
            if (turn("the room does not open")) return
            if (answer.statusCode < 500) refused = true
            else if (!waits && !again("Facebook has trouble", BREATH)) fail("Facebook's call page did not open")
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame || !isFront(view)) return
            note("the page did not come, error ${error.errorCode} ${CallPage.fault(error.description?.toString())}")
            if (turn("the room does not open", counts = false)) return
            came = false
            if (!waits && !holdOut("the network failed") && !again("the network failed", BREATH)) fail(NOTHING)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // They share one, so the page beside that of the room is gone with it.
            if (straight) rang?.let {
                rang = null
                asks = 0
                remove(it)
            }
            if (!isFront(view)) return true
            note(if (detail.didCrash()) "the browser crashed" else "the phone ended the browser")
            broken = true
            if (turn("the browser is gone")) return true
            if (chat || !again("the browser is gone")) fail(if (phase == CallPage.Phase.OPENING) CallPage.FAILED else CallPage.LOST)
            return true
        }
    }

    /** Whether the call depends on this page now. What becomes of the one that rang no longer matters once it has opened the call. */
    private fun isFront(view: WebView): Boolean = view === (call ?: rang)

    /** Reads the page whenever it says that something has changed, and a few times a second in any case, for as long as the call lasts. */
    private val look = object : Runnable {
        override fun run() {
            main.removeCallbacks(this)
            if (closed || failed != null || phase == CallPage.Phase.ENDED) return
            call?.awake = awake // the page of a call may have come later
            listen()
            if (call == null || straight) handOn()
            (call ?: rang)?.let(::read)
            if (straight) stay()
            if (answered && phase == CallPage.Phase.OPENING && SystemClock.elapsedRealtime() - since > OPENING) {
                tap(CallPage.Tap.END)
                return fail(CallPage.FAILED)
            }
            main.postDelayed(this, if ((answered || declined != null) && phase == CallPage.Phase.OPENING) WAITING else LOOKING)
        }
    }

    /** While the page of the room is in charge: looks at the one beside it, and whether that has to take over. */
    private fun stay() {
        peek()
        if (!answered) return
        shortcut.leaves(Shortcut.Look(phase, opener.at, sight.door?.ready == true, sight.live > 0, rings), tapped, SystemClock.elapsedRealtime())?.let { turn(it) }
    }

    private val stirs = AtomicBoolean()

    /** The page has changed. Comes from a thread of the browser. */
    private fun stirred() {
        if (stirs.compareAndSet(false, true)) main.post {
            stirs.set(false)
            // While nobody waits for it, the page is left in peace to load: it changes all the time then, and every look costs it some.
            if (!fed) Unit else if (incoming && !answered && declined == null) listen() else look.run()
        }
    }

    /** Whether the page that listens has heard the ring by now. */
    private fun listen() = ear?.evaluateJavascript(CallPage.HEARD) { heard ->
        val sound = CallPage.handOn(heard)
        if (closed || ear == null || sound == null) return@evaluateJavascript
        ring = sound
        note("the ring was heard, ${seconds(opened)} after the page began")
        deafen()
        if (call == null || straight) handOn()
    }

    private var question = 0L // when the page was asked last, or 0 when it has answered
    private var pages = 0 // so that a late answer is known as that
    private var more = false // it changed since
    private var watched = 0L

    /** Asks the page what it shows. One question at a time: a page that is busy would only answer all of them at once. */
    private fun read(window: WebView) {
        val now = SystemClock.elapsedRealtime()
        if (now - watched > WATCHING) watch(window)
        if (question > 0 && now - question < BUSY) {
            more = true
            return
        }
        question = now
        more = false
        val number = ++pages
        window.evaluateJavascript(CallPage.look(if (window === rang) door else null)) { json ->
            if (number == pages) question = 0
            if (closed || failed != null) return@evaluateJavascript
            if (json == null || json == "null") watch(window)
            if (!waits && phase != CallPage.Phase.ENDED && isFront(window)) seen(window, CallPage.read(json, phase, ring = window === rang))
            if (more && question == 0L) main.post(look)
        }
    }

    /** Gives the ring to the page that waits for it, again if that was opened anew. It may have been heard long before there was one. */
    private fun handOn() {
        val sound = ring?.takeIf { !handed && (straight || opener.pressed == 0) } ?: return
        rang?.evaluateJavascript(sound) { took ->
            if (took != "true" || closed || handed) return@evaluateJavascript
            handed = true
            note("the ring was handed on")
        }
    }

    private var sight = CallPage.Sight()

    /** What there is to press in Messenger's own page. */
    private val door get() = if (incoming) CallPage.Tap.ACCEPT else if (video) CallPage.Tap.DIAL_VIDEO else CallPage.Tap.DIAL

    private fun seen(window: WebView, now: CallPage.Reading) {
        if (now.login) return fail(CallPage.CHECK)
        sight = now.sight
        // Nothing should get a connection before somebody has answered. Should it ever, that page goes at once.
        if (straight && !answered && now.on && turn("the room let itself in")) return
        // The caller is told of by the engine too. If the room only did not let anybody in, the call still rings.
        if (now.phase == CallPage.Phase.ENDED && turn("the room says that it is over")) return
        if (now.phase != phase) note("${phase.name.lowercase()} → ${now.phase.name.lowercase()}" + if (now.phase == CallPage.Phase.ENDED) "" else waited())
        if (window === call) {
            if (phase == CallPage.Phase.OPENING && (now.phase == CallPage.Phase.CALLING || now.phase == CallPage.Phase.TALKING)) remember(dials)
            phase = now.phase
            onRead(if (offline && !came) now.copy(offline = true) else now)
            if (straight && phase == CallPage.Phase.TALKING) arrived()
            if (now.sight.tune && !sung && !incoming) {
                sung = true
                window.evaluateJavascript(CallPage.TUNE) { said -> CallPage.tune(said)?.let { note("the page's own ringing came, ${it.size / 1000} KB"); onTune(it) } }
            }
            pulse.stops(now, SystemClock.elapsedRealtime())?.let { return fail(it) }
            if (phase != CallPage.Phase.OPENING) return
        }
        if (!answered && declined == null) return if (now.known) awaits() else Unit
        press(window)
        val waited = SystemClock.elapsedRealtime() - since
        if (answered && told < TELLING.size && waited > TELLING[told]) {
            told++
            note("after ${waited / 1000} s, pressed ${opener.pressed} times, ${CallPage.tells(sight)}")
        }
    }

    /** Nobody has called, answered or declined yet: remembers since when the button is there, for whoever does. */
    private fun awaits() {
        val now = SystemClock.elapsedRealtime()
        if (sight.door?.run { ready && taken } == true) {
            if (ready == 0L) ready = now
            if (call == null) vanished = 0
        } else if (!incoming || call != null) ready = 0 else if (ready > 0) lapses(now) { ready = 0 }
    }

    /** The page took its question back: the caller gave up, or it was answered elsewhere. [forget] is done once that is sure. */
    private fun lapses(now: Long, forget: () -> Unit) {
        if (vanished == 0L) vanished = now else if (now - vanished > VANISHING) {
            forget()
            if (answered || declined != null) return
            note("the page has stopped ringing")
            CallReceiver.lapsed(context, peer)
        }
    }

    /** Works the one button on which the call depends: to begin it, or in the page that rings, to take it or not. */
    private fun press(window: WebView) {
        val what = if (window === call) CallPage.Tap.START else if (declined == null) door else CallPage.Tap.DECLINE
        // The door that was read is the one to accept. That to decline is beside it.
        if (what == door && !incoming && sight.door == null && opener.pressed == 0 && SystemClock.elapsedRealtime() - since > (if (sight.loaded) SEEKING else SEEKING * 2) && comeBack()) return
        val move = opener.next(if (what == CallPage.Tap.DECLINE) sight.copy(door = sight.door?.copy(free = false)) else sight, SystemClock.elapsedRealtime(), moaned)
        when (move) {
            Opener.Move.WAIT -> return
            Opener.Move.AGAIN, Opener.Move.GIVE_UP -> {
                if (!incoming && !came && !waits && answered) {
                    if (!holdOut("nothing comes")) fail(NOTHING)
                    return
                }
                if (declined == null && !(move == Opener.Move.AGAIN && again("the button does not come")) && !dial() && !comeBack()) fail(if (window === call) opener.why(sight) else CallPage.FAILED)
                return
            }
            Opener.Move.CLEAR -> {
                note("puts a question away")
                window.evaluateJavascript(CallPage.CLEAR, null)
                return
            }
            else -> Unit
        }
        val finger = move == Opener.Move.FINGER && window.isAttachedToWindow && window.width > 0
        note("presses ${what.key}${if (finger) " by finger" else ""}${if (opener.pressed > 1) ", ${opener.pressed}. time" else waited()}")
        if (finger) sight.door?.let { touch(window, it) } else window.evaluateJavascript(CallPage.tap(what)) { found ->
            // The caller hears it now. Where there was no such button yet it is tried again.
            if (found == "true" && declined != null && !settled) {
                note("the page said no${waited()}")
                main.removeCallbacks(settling)
                main.postDelayed(settling, SAYING)
            }
        }
        if (opener.pressed == 1 && window === rang) deafen()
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
        watched = SystemClock.elapsedRealtime()
        if (straight && answered && window === call) window.evaluateJavascript(CallPage.GO, null) // it may have opened anew just when somebody answered
        window.evaluateJavascript("(window.glassengerPage?1:0)+(window.glassengerVideo?2:0)+(window.glassengerRing?4:0)") { there ->
            if (closed) return@evaluateJavascript
            val has = there?.toIntOrNull() ?: return@evaluateJavascript
            if (has and 4 == 0 && window === rang) window.evaluateJavascript(CallPage.HEARS, null)
            if (has and 1 == 0) window.evaluateJavascript(eyes, null)
            if (has and 2 == 0 && window === call) window.evaluateJavascript("$pictures;window.glassengerVideo&&(glassengerVideo.allow($camera),glassengerVideo.part($part))") { film() }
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
        private const val WAITING = 100L // somebody waits, and every look counts
        private const val WATCHING = 1_000L
        private const val BUSY = 1_500L // or the answer got lost with the page that was asked
        private const val VANISHING = 6_000L // a page that only draws itself anew must not cost anybody a call
        private const val SEEKING = 6_000L // for the button of a chat
        private const val CALLS = 2 // how often a button is pressed that calls somebody
        private const val DIALS = "dials"
        private const val ROOMS = "rooms ${BuildConfig.VERSION_CODE}"
        private const val BESIDE = 2_500L
        private const val PARTING = 300L // for the page to hear that it is to be quiet
        private const val OPENING = 150_000L // Opener gives up long before
        private const val SEEDING = 6_000L // only for a page that never says it is there. The first one after a while can take seconds.
        private const val NOTHING = "No connection"
        private const val FRESH = 1_000L
        private const val BREATH = 1_500L // for a phone that changes its network
        private val TELLING = longArrayOf(5_000, 14_000)
        private const val DECLINING = 25_000L
        private const val SAYING = 1_200L
        private const val ENDING = 1_000L // a little less than that

        const val PROCESS = ":call"

        fun isHere(): Boolean = Application.getProcessName().endsWith(PROCESS)

        private var used: String? = null
        private var warm = false // this process has made a browser before

        /** The folders in which the browser keeps what belongs to calls of an account. */
        fun folder(account: String) = "call$account"

        /** [stand] gives pages that stand in for Facebook's, for trying out how this gets along with them: that of the call, or of the chat. */
        fun open(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean, room: Room? = null, stand: ((chat: Boolean) -> String)? = null): CallBrowser {
            // Once per process, which ends with the call or goes on with the next one of the same account.
            if (used != account) runCatching { WebView.setDataDirectorySuffix(folder(account)) }.onSuccess { used = account }
            check(used == account) { "This process belongs to another account" }
            return CallBrowser(context, account, self, peer, incoming, video, room, stand).also { it.start(first = !warm) }.also { warm = true }
        }
    }
}
