package io.github.ducanhdz208.glassenger.call

import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Facebook's own call page, which carries a call behind Glassenger's screen: its address, the scripts that read it and work its
 * buttons, and what a reading means. The page sets up, encrypts and ends the call. It is asked for in English, because its
 * buttons are known by their labels only.
 *
 * How the page is opened and worked, and how it is made to ring, is taken from Pigeon (github.com/DavidScann/pigeon, AGPL).
 */
object CallPage {
    const val HOME = "https://www.facebook.com/"

    /** Where Facebook sends people instead in some countries, Vietnam among them. */
    const val WEB = "https://web.facebook.com/"

    /** What every page of a call is fetched from before anything else: Facebook itself, and where it keeps its scripts. */
    val FIRST = listOf(HOME, "https://static.xx.fbcdn.net/")

    /** In the order of a call. */
    enum class Phase { OPENING, CALLING, TALKING, ENDED }

    /** [key] is its name in `call_page.js`. */
    enum class Tap(val key: String, val label: String, val asked: Boolean = false) {
        START("start", "(start|join)( the)?( voice| video)? call|join( now)?|rejoin( the)?( call)?|bắt đầu (cuộc )?gọi( thoại| video)?|tham gia( cuộc gọi)?"),
        END("end", "(end|leave)( the)? call|hang up|kết thúc( cuộc gọi)?|rời (khỏi )?cuộc gọi"),
        MUTE("mute", "mute mic.*|tắt (tiếng )?mic.*"),
        UNMUTE("unmute", "unmute mic.*|bật (tiếng )?mic.*"),
        CAMERA_ON("cameraOn", "turn on (video|camera)|turn (video|camera) on|start video|enable (video|camera)|bật (video|camera|máy ảnh)"),
        CAMERA_OFF("cameraOff", "turn off (video|camera)|turn (video|camera) off|stop video|disable (video|camera)|tắt (video|camera|máy ảnh)"),
        ACCEPT("accept", "accept|chấp nhận|trả lời", true),
        DECLINE("decline", "decline|từ chối", true),

        // At the top of a chat in Messenger's own page.
        DIAL("dial", "(start |make )?(an? )?(voice|audio) call|(bắt đầu )?(cuộc )?gọi thoại"),
        DIAL_VIDEO("dialVideo", "(start |make )?(an? )?video call|(bắt đầu )?(cuộc )?gọi video"),
    }

    /** The button on which a page hangs, or none in the page of the call itself, which has more than one. */
    private val doors = listOf(Tap.ACCEPT, Tap.DIAL, Tap.DIAL_VIDEO)

    private const val REDIAL = "redial|gọi lại"

    /** Puts a question away without a yes to anything. */
    private const val CLOSE = "close|not now|dismiss|đóng|để sau|lúc khác|bỏ qua"

    /** The same, but only where there is nothing else to say. */
    private const val NOTED = "ok|got it|đã hiểu"

    /** Other buttons that such pages can have. Only for the technical log, which may hold these names and nothing that the page says. */
    private val SIGNS = linkedMapOf(
        "redial" to REDIAL, "close" to CLOSE, "noted" to NOTED, "cancel" to "cancel|hủy|huỷ", "continue" to "continue|tiếp tục", "allow" to "allow.*|cho phép.*", "retry" to "(try again|retry|reload.*|refresh.*)|thử lại|tải lại.*",
        "login" to "log ?in|đăng nhập", "settings" to ".*settings|cài đặt.*", "more" to "more.*|xem thêm|khác", "share" to "(share|present).*screen.*|chia sẻ màn hình.*", "cookies" to ".*cookies.*",
    )

    /** The one button that has to be pressed for the call to go on. [taken] is whether the page's scripts have it yet, [free] whether nothing lies over it. [x] and [y] are in widths of the page. */
    data class Door(val ready: Boolean, val taken: Boolean, val free: Boolean, val x: Float = 0f, val y: Float = 0f)

    /** The page around that button, in words known beforehand. [fetched] is how many files it got so far. */
    data class Sight(
        val door: Door? = null, val aside: Boolean = false, val live: Int = 0, val asked: Int = 0, val given: Int = 0, val refused: Int = 0, val why: String = "", val host: String = "", val lang: String = "",
        val loaded: Boolean = false, val dialogs: Int = 0, val strange: Int = 0, val signs: List<String> = emptyList(), val states: List<String> = emptyList(), val fetched: Int = 0,
        val says: List<String> = emptyList(), val others: List<String> = emptyList(), val tune: Boolean = false,
    )

    /**
     * What the page shows. [known] is whether it said anything, [end] whether it has the button to hang up, and [on] whether a connection stands. [shape] is how wide the picture is for its height, and
     * [offline] whether the page has not come yet for want of a network.
     */
    data class Reading(
        val phase: Phase, val start: Boolean = false, val login: Boolean = false, val muted: Boolean = false, val reason: String? = null, val rings: Boolean = false,
        val camera: Boolean = false, val cameraReady: Boolean = false, val theirs: Boolean = false, val mine: Boolean = false, val sight: Sight = Sight(),
        val known: Boolean = false, val end: Boolean = false, val on: Boolean = false, val shape: Float = 0f, val offline: Boolean = false,
    ) {
        /** Whether the call has begun and its page has the switch of the camera. */
        val switches get() = (end || on) && cameraReady

        /** Whether the other one is shown the camera. In a call that is what the page's button says: one's own picture can run here while they see nothing. */
        val films get() = if (switches) camera else camera || mine
    }

    private val random = SecureRandom()

    fun isAccount(id: String): Boolean = id.length in 1..24 && id.all { it in '0'..'9' }

    fun newNonce(): String = java.lang.Long.toHexString(random.nextLong() or Long.MIN_VALUE)

    /** Ensures Meta's E2EE call flag exists on whichever facebook.com origin (www or web) loads the room. */
    fun seedE2ee(nonce: String): String {
        require(nonce.isNotEmpty() && nonce.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' })
        return "(function(){try{var o=JSON.parse(localStorage.getItem('isE2eeMandated')||'{}');o['$nonce']='true';localStorage.setItem('isE2eeMandated',JSON.stringify(o));}catch(e){localStorage.setItem('isE2eeMandated',JSON.stringify({'$nonce':'true'}));}})()"
    }

    fun isAllowedHost(host: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        return h == "facebook.com" || h.endsWith(".facebook.com") ||
            h == "messenger.com" || h.endsWith(".messenger.com") ||
            h == "meta.com" || h.endsWith(".meta.com")
    }

    /** Where calls run: Facebook's page at either of its addresses, and Messenger's. */
    private val CALL_HOSTS = setOf("facebook.com", "www.facebook.com", "web.facebook.com", "m.facebook.com", "messenger.com", "www.messenger.com")

    /** Whether a page at this address may have the microphone and the camera: fewer than it may go to. */
    fun mayHear(scheme: String?, host: String?, port: Int): Boolean = scheme == "https" && (port == -1 || port == 443) && host.orEmpty().lowercase().trimEnd('.') in CALL_HOSTS

    /** The cookies that Facebook itself keeps from the scripts of its pages. Its others, such as the number of the account, are read by them. */
    private val HIDDEN = setOf("xs", "datr", "sb", "fr")

    /** One cookie of the login as the browser takes it, or null where its name or its value would say more than that. */
    fun cookie(name: String, value: String): String? {
        if (name.isEmpty() || name.any { it in ";=\r\n" } || value.any { it in ";\r\n" }) return null
        return "$name=$value; Domain=.facebook.com; Path=/; Secure" + if (name in HIDDEN) "; HttpOnly" else ""
    }

    /** An empty page of our own at an address of Facebook that makes the same note there: the call may open at either. */
    fun seeds(nonce: String): String = "<!DOCTYPE html><link rel=icon href=\"data:,\"><body bgcolor=black><script>${seedE2ee(nonce)}</script>"

    /**
     * A page of our own at Facebook's address that goes on to the call. Messenger notes that a call is encrypted before it opens
     * one, and the server refuses a call of which the page knows nothing.
     */
    fun begins(
        peer: String, video: Boolean, call: Long = 1 + (random.nextLong() ushr 11), nonce: String = newNonce(),
    ): String {
        require(isAccount(peer))
        return opens("", peer, video, call, nonce, "&users_to_ring%5B0%5D=$peer")
    }

    /** The same for a call that rings already, by the [room] in which it waits. It rings nobody: should the call be over by then, nobody is called back. */
    fun joins(peer: String, video: Boolean, room: Room, call: Long = 1 + (random.nextLong() ushr 11), nonce: String = newNonce()): String {
        require(isAccount(peer) && isAccount(room.number))
        return opens(room.number, peer, video, call, nonce, "&server_info_data=${java.net.URLEncoder.encode(room.servers, "UTF-8")}")
    }

    private fun opens(room: String, peer: String, video: Boolean, call: Long, nonce: String, more: String): String {
        val url = HOME + "groupcall/ROOM:$room/?call_id=$call&has_video=$video&initialize_video=$video&is_e2ee_mandated=true&nonce=$nonce" +
            "&peer_id=$peer&referrer_context=zenon_precall&thread_type=15&use_joining_context=true$more&locale=en_US"
        return "<!DOCTYPE html><body bgcolor=black><script>${seedE2ee(nonce)};location.replace('$url')</script>"
    }

    /**
     * Before any script of a page that is opened while it still rings: whatever the page does by itself, it gets no connection until somebody has
     * answered. Nobody can get into a call without an offer or an answer of the browser, and those wait here.
     */
    const val HOLDS = "(function(){var Own=window.RTCPeerConnection;if(!Own||window.glassengerGo)return;var open,gate=new Promise(function(y){open=y});" +
        "window.glassengerGo=function(){open();return true};['createOffer','createAnswer'].forEach(function(name){var real=Own.prototype[name];" +
        "Own.prototype[name]=function(){var me=this,said=arguments;return gate.then(function(){return real.apply(me,said)})}})})()"

    /** Somebody has answered. */
    const val GO = "window.glassengerGo?glassengerGo():false"

    /** Before the page of a room is closed because the call is taken elsewhere: on its way out it must not tell the other one that it is over. */
    const val HUSHES = "(function(){var n=function(){};[[window.WebSocket,'send'],[window.XMLHttpRequest,'send'],[window.MessagePort,'postMessage'],[window.BroadcastChannel,'postMessage']]" +
        ".forEach(function(w){if(w[0])w[0].prototype[w[1]]=n});try{navigator.sendBeacon=function(){return true};window.fetch=function(){return new Promise(n)}}catch(e){}" +
        "(window.glassengerCalls||[]).forEach(function(c){c.close()})})()"

    /** Names that the address of a call page is known to have. */
    private val ASKS = listOf(
        "av", "call_id", "has_video", "initialize_video", "is_e2ee_mandated", "nonce", "referrer_context", "thread_type", "users_to_ring[0]", "users_to_ring", "use_joining_context", "peer_id", "server_info_data",
        "locale", "auto_join", "call_trigger", "use_www", "use_dapp", "has_seen_interstitial", "group_thread_id", "multiway_www_tier", "multiway_core_tier",
    )

    /** For the log: what the address of a call has that Facebook opened by itself, by names only, and whether [room] says the same. */
    fun address(url: String, room: Room?): String {
        val asks = url.substringAfter('?', "").substringBefore('#').split('&').filter { it.isNotEmpty() }.associate {
            java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }
        val known = asks.keys.filter { it in ASKS }
        return "its address has " + known.joinToString(" ").ifEmpty { "nothing known" } + (if (asks.size > known.size) " and ${asks.size - known.size} others" else "") +
            if (room == null) ", no room was told" else ", the room is the one that was told: ${"ROOM:${room.number}/" in url}, so are the servers: ${asks["server_info_data"] == room.servers}"
    }

    /** Messenger's own page, where a call rings. It answers, and opens the call page itself in a second window, as it does for a call from there. */
    fun rings(peer: String): String {
        require(isAccount(peer))
        return HOME + "messages/e2ee/t/$peer/?locale=en_US"
    }

    /**
     * A page of our own that hears the ring, beside [rings]: Facebook says it at once, again after five seconds, and then not for
     * long, and its own page is often not up in time. What was heard waits in `heard`.
     */
    fun listens(account: String, peer: String): String {
        require(isAccount(account) && isAccount(peer))
        return "<!DOCTYPE html><script>window.heard='';(function(){" +
            "var s=new WebSocket('wss://gateway.facebook.com/ws/rpsignaling?x-dgw-appid=2220391788200892&x-dgw-appversion=0" +
            "&x-dgw-authtype=1%3A0&x-dgw-version=5&x-dgw-uuid=$account&x-dgw-tier=prod&x-dgw-loggingid='+crypto.randomUUID()+'" +
            "&x-dgw-deviceid='+crypto.randomUUID()+'&x-dgw-app-stream-group=group1&x-dgw-app-useUnifiedStream=true'),met=false;" +
            "s.binaryType='arraybuffer';s.onmessage=function(e){" +
            "if(!met){met=true;s.send(new Uint8Array([15,0,0,2,0,0,123,125]));return}" +
            "var b=new Uint8Array(e.data),t='';b.forEach(function(c){t+=String.fromCharCode(c)});" +
            "if(b[0]!==13||t.indexOf('$peer')<0||t.indexOf('a=group:BUNDLE')<0)return;" +
            "window.heard=btoa(t.slice(0,7)+String.fromCharCode(b[7]&127)+t.slice(8));s.close();try{glassengerStir.stir()}catch(e){}}})()</script>"
    }

    const val HEARD = "window.heard||''"

    /** In [rings] before its own scripts: finds its connection, so that what was heard can be handed on. */
    const val HEARS = "(function(){if(window.glassengerRing)return;var Own=window.WebSocket,at=null,ready=false,had=false,kept='';" +
        "if(!Own)return;var give=function(){if(!kept||!ready||had)return;had=true;" +
        "at.dispatchEvent(new MessageEvent('message',{data:Uint8Array.from(atob(kept),function(c){return c.charCodeAt(0)}).buffer}))};" +
        "window.glassengerRing=function(ring){if(kept)return false;kept=ring;give();return true};" +
        "window.WebSocket=new Proxy(Own,{construct:function(t,a){var s=new t(a[0],...a.slice(1));" +
        "if(String(a[0]).indexOf('/ws/rpsignaling')>0){at=s;ready=false;var n=0;s.addEventListener('message',function(e){" +
        "if(e.data&&e.data.byteLength>1000)had=true;" +
        "if(++n===2){ready=true;setTimeout(give,100)}})}return s}})})()"

    private val sound = Regex("\"[A-Za-z0-9+/]{100,}={0,2}\"")

    /**
     * Hands on what [HEARD] gave, or null when that was nothing. The page says true once it has it, and nothing while it is still on its way:
     * the ring is often heard before.
     */
    fun handOn(heard: String?): String? = heard?.takeIf { sound.matches(it) }?.let { "window.glassengerRing&&window.glassengerRing($it)" }

    private fun said(label: String) = "/^($label)$/i"

    /** From where `call_page.js` may fetch the page's own ringing: Facebook's servers, and what the page has made itself. A regular expression, also for JavaScript. */
    const val SOUNDS = "^(?:blob:|data:|https:\\/\\/(?:[a-z0-9-]+\\.)*(?:fbcdn\\.net|facebook\\.com|messenger\\.com)(?::443)?\\/)"

    /** The labels, for `call_page.js`. Run before it. */
    val WORDS: String = "window.glassengerSaid={" + Tap.entries.joinToString("") { "${it.key}:${said(it.label)}," } + "redial:${said(REDIAL)},close:${said(CLOSE)},noted:${said(NOTED)}," +
        "call:${said(listOf(Tap.START, Tap.END, Tap.ACCEPT, Tap.DECLINE).joinToString("|") { it.label })}," +
        "signs:{" + (Tap.entries.map { it.key to it.label } + SIGNS.toList()).joinToString(",") { (name, label) -> "$name:${said(label)}" } + "},sounds:/$SOUNDS/i};"

    /** [door] is the button that counts in one of Messenger's pages, a question where it is to accept, and null in the page of the call. */
    fun look(door: Tap?): String {
        require(door == null || door in doors)
        return "window.glassengerPage?glassengerPage.look(glassengerSaid,${door?.let { "'${it.key}'" }},${door?.asked == true}):null"
    }

    const val CLEAR = "window.glassengerPage?glassengerPage.clear(glassengerSaid):false"

    fun tap(what: Tap): String = "window.glassengerPage?glassengerPage.tap(${said(what.label)},${what.asked}):false"

    /**
     * [was] is the phase so far: a call that has begun is never opening again. [ring] is whether it is the page that rings. That is a whole
     * chat, where every missed call has a button to call back. It says nothing about this one.
     */
    fun read(json: String?, was: Phase, ring: Boolean = false): Reading {
        val page = try {
            JSONObject(json ?: return Reading(was))
        } catch (_: JSONException) {
            return Reading(was)
        }
        if (ring) return Reading(was, login = page.optBoolean("login"), rings = page.optBoolean("rings"), sight = sight(page), known = true)
        val muted = page.optBoolean("muted")
        val text = page.optString("text")
        val reason = reason(text)
        // Not every page offers to call again.
        val unheard = !page.optBoolean("end") && !page.optBoolean("on") && (was == Phase.CALLING && reason != null || (was == Phase.CALLING || was == Phase.TALKING) && SAYS_OVER.containsMatchIn(text))
        if (was == Phase.ENDED || page.optBoolean("redial") || unheard) return Reading(Phase.ENDED, muted = muted, reason = reason ?: UNSTARTED.takeIf { was == Phase.OPENING }, known = true)
        val start = page.optBoolean("start")
        // A connection that stands is a call, whatever the button to end it is called.
        val on = page.optBoolean("end") || page.optBoolean("on") && !start
        val video = page.optJSONObject("video")
        return Reading(
            if (!on) was else if (page.optBoolean("on") || was == Phase.TALKING) Phase.TALKING else Phase.CALLING,
            start = !on && was == Phase.OPENING && start, login = page.optBoolean("login"), muted = muted, rings = !on && page.optBoolean("rings"),
            camera = page.optBoolean("camera"), cameraReady = page.optBoolean("cameraReady"), theirs = video?.optBoolean("theirs") == true, mine = video?.optBoolean("mine") == true,
            sight = sight(page).copy(says = hints(page.optString("text"))), known = true, end = page.optBoolean("end"), on = page.optBoolean("on"),
            shape = video?.optDouble("shape", 0.0)?.toFloat()?.takeIf { it.isFinite() && it > 0 } ?: 0f,
        )
    }

    private val STATES = listOf("new", "connecting", "connected", "disconnected", "failed", "closed")
    private val PROBLEMS = listOf("NotAllowedError", "NotFoundError", "NotReadableError", "OverconstrainedError", "SecurityError", "AbortError", "InvalidStateError", "TypeError")

    private fun sight(page: JSONObject): Sight {
        val door = page.optJSONObject("door")?.let {
            Door(it.optBoolean("ready"), it.optBoolean("taken"), it.optBoolean("free"), it.optDouble("x", 0.0).toFloat(), it.optDouble("y", 0.0).toFloat())
        }
        val mic = page.optJSONObject("mic") ?: JSONObject()
        val signs = page.optJSONArray("signs")
        val states = page.optJSONObject("states") ?: JSONObject()
        val known = Tap.entries.map { it.key } + SIGNS.keys
        val why = mic.optString("why")
        return Sight(
            door, page.optBoolean("aside"), page.optInt("live"), mic.optInt("asked"), mic.optInt("given"), mic.optInt("refused"), if (why.isEmpty() || why in PROBLEMS) why else "another problem",
            place(page.optString("host")), page.optString("lang").lowercase().take(2).takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }.orEmpty(), page.optBoolean("loaded"),
            page.optInt("dialogs"), page.optInt("strange"), (0 until (signs?.length() ?: 0)).map { signs!!.optString(it) }.filter { it in known }.distinct(),
            STATES.filter { states.optInt(it) > 0 }.map { "${states.optInt(it)} $it" }, page.optInt("fetched"),
            others = page.optJSONArray("labels")?.let { all -> (0 until all.length()).mapNotNull { known(all.optString(it)) }.distinct().take(8) }.orEmpty(), tune = page.optBoolean("tune"),
        )
    }

    /** Which of the addresses of Facebook this is. */
    fun place(host: String): String = when (host.lowercase()) {
        "" -> ""
        "www.facebook.com" -> "www"
        "web.facebook.com" -> "web"
        "m.facebook.com" -> "m"
        "www.messenger.com" -> "messenger"
        else -> if (isAllowedHost(host)) "another of Facebook's" else "elsewhere"
    }

    /** What a page that does not get on looks like, for the technical log. Never a word of the page itself. */
    fun tells(sight: Sight): String = listOfNotNull(
        "on ${sight.host.ifEmpty { "nothing" }}" + (if (sight.lang.isEmpty()) "" else " in ${sight.lang}") + if (sight.loaded) "" else ", still loading",
        "buttons: ${sight.signs.joinToString(" ").ifEmpty { "none known" }} and ${sight.strange} others" + if (sight.others.isEmpty()) "" else sight.others.joinToString(", ", " (", ")"),
        sight.door?.let { door ->
            "the button is " + listOfNotNull(if (door.ready) "ready" else "off", if (door.taken) null else "not taken by the scripts yet", if (door.free) null else "covered").joinToString(", ")
        },
        "${sight.dialogs} questions".takeIf { sight.dialogs > 0 },
        if (sight.asked == 0) "microphone not asked for" else "microphone asked for ${sight.asked}, given ${sight.given}, refused ${sight.refused}" + if (sight.why.isEmpty()) "" else " (${sight.why})",
        "connections: ${sight.states.joinToString(", ").ifEmpty { "none" }}",
        sight.says.takeIf { it.isNotEmpty() }?.joinToString(", ", "says: "),
    ).joinToString("; ")

    /** What a page may say when a call does not go on. The log gets the names, never the words. */
    private val HINTS = listOf(
        "went wrong" to "went wrong|đã xảy ra lỗi", "try again" to "try again|thử lại", "unavailable" to "unavailable|not available|isn't available|không khả dụng", "connecting" to "connecting|đang kết nối",
        "starting" to "starting|joining|đang bắt đầu|đang tham gia", "ready" to "ready to (call|join)|sẵn sàng", "browser" to "browser|trình duyệt", "microphone" to "microphone|micrô", "permission" to "permission|allow access|quyền",
        "log in" to "log in|đăng nhập", "encryption" to "encrypt|mã hóa|mã hoá", "not allowed" to "can't call|cannot call|unable to|not allowed|không thể gọi", "ringing" to "ringing|calling|đang gọi|đổ chuông", "ended" to "call ended|cuộc gọi đã kết thúc",
    ).map { (name, words) -> name to Regex(words, RegexOption.IGNORE_CASE) }

    fun hints(text: String): List<String> = text.replace('\u2019', '\'').let { said -> HINTS.filter { it.second.containsMatchIn(said) }.map { it.first } }

    private val SAYS_OVER = Regex("call (has )?ended|cuộc gọi đã kết thúc", RegexOption.IGNORE_CASE)

    private val REACT = Regex("react(?:js\\.org| error).{0,40}?(\\d{2,4})", RegexOption.IGNORE_CASE)
    private val POLICY = Regex("policy violation: ?([a-z-]{3,30})", RegexOption.IGNORE_CASE)
    private val POLICIES = listOf("microphone", "camera", "autoplay", "unload", "compute-pressure", "display-capture", "speaker-selection", "bluetooth", "storage-access", "encrypted-media", "local-network-access")
    private val MISHAPS = listOf(
        "NotAllowedError", "NotFoundError", "NotReadableError", "SecurityError", "TypeError", "ReferenceError", "SyntaxError", "RangeError", "InvalidStateError", "OperationError", "DataCloneError", "QuotaExceededError",
        "AbortError", "NetworkError", "ChunkLoadError", "Content Security Policy", "CORS policy", "Failed to load resource", "WebSocket", "Permissions policy violation", "WebAssembly", "Mixed Content",
    )

    private val INVARIANT = Regex("invariant[^#]{0,40}#(\\d{1,8})", RegexOption.IGNORE_CASE)

    /** Words of a program and its buttons, none of which can be a name. Everything else is left out of the log. */
    private val PLAIN = (
        "a an and are as at be by can cannot can't could did do does doesn't during either empty for from had has have if in into is it its missing must never no not of on only or out should than that the there this to too unless until was were when while will with without would your " +
            "abort aborted accept access account action active actor add already another api app argument array async attempt audio await bad block blocked browser buffer bundle button call caller calling calls camera cancelled cannot caught chat chats check chrome client close closed code component conference config connect connected connection context continue conversation conversations create created creating " +
            "data database decrypt default define defined denied description device devices different disabled disconnected duplicate enable enabled encrypt encrypted encryption end ended endpoint error errors exception exist exists expected expired failed failure fatal feature fetch file find found function gateway generate get given got group handle handler history id identity ids ignored index info information init initialize initialized input internal " +
            "invalid invariant invite join joining json key keys language leave length level link load loaded loading local lock log login logged mandated media menu message messages method microphone missing mode module more mute mutation name navigation network new nonce nonfatal null number object offer open opened operation option options origin other page parameter params parse participant participants peer pending permission person phone pin platform play policy " +
            "popup port possible primary product profile promise properties property protocol provided provider query queue read reading ready reason receive received recipient record reject rejected remote render request requested require required requires requiring resolve resource response restore result retry return returned ring room route run script sdk search secure see send sending server service session set settings setup signaling start started starting state status stop storage store stream string " +
            "subscribe subsequent success supported sync table task thread threads thrown time timed timeout token track transaction transport try trying type types unable unavailable uncaught undefined unexpected unhandled unknown unload unmute unsupported update url use user users valid value values version video view voice wait waiting warning wasm web window worker write wrong yet"
        ).split(' ').toSet()
    private val PROGRAM = Regex("(Zenon|RTWeb|RTC|MAW|MWE|MWX|MWP|E2ee|E2EE|Comet|Relay|GraphQL|Multiway|Signaling|FrameEncryption|IndexedDB|ErrorUtils|DOMException|Promise)[A-Za-z0-9_]{0,40}|[a-z]{2,12}(?:E2ee|E2EE|Id|ID|Key|Error|State|Manager)[A-Za-z]{0,20}")
    private val NUMBERED = setOf("error", "code", "status", "invariant", "#")

    /** A complaint of the page with everything taken out that is not from its program, for the log. */
    fun masked(message: String): String {
        val told = StringBuilder()
        var last = ""
        for (word in Regex("https?:\\S+|#|[\\p{L}\\p{N}_]+(?:'[a-z]+)?").findAll(message.take(600).replace('\u2019', '\'')).map { it.value }) {
            val fits = word.lowercase() in PLAIN || PROGRAM.matches(word) || word.length <= 6 && word.all { it in '0'..'9' } && last in NUMBERED || word == "#"
            val next = if (fits) word else "…"
            last = word.lowercase()
            if (next == "…" && told.endsWith("…")) continue
            if (told.length + next.length > 170) break
            if (told.isNotEmpty() && !told.endsWith("#")) told.append(' ')
            told.append(next)
        }
        return told.toString()
    }

    /** The label of a button, if it is nothing but such words. */
    fun known(label: String): String? = label.trim().lowercase().takeIf { it.length in 2..40 && it.split(' ').all { word -> word in PLAIN } }

    /** The page's own sound of a phone that rings, as `call_page.js` hands it over: what kind of file, and what is in it. */
    fun tune(json: String?): ByteArray? {
        val said = Regex("\"([A-Za-z0-9+/]{200,}={0,2})\"").matchEntire(json.orEmpty())?.groupValues?.get(1) ?: return null
        return runCatching { java.util.Base64.getDecoder().decode(said) }.getOrNull()?.takeIf { it.size in 500..3_000_000 && isSound(it) }
    }

    /**
     * Whether a file begins like a sound that the phone plays: Ogg, MP3, MP4, WAV or WebM. The page could hand over anything, and it goes to the
     * phone's player.
     */
    fun isSound(file: ByteArray): Boolean {
        fun at(from: Int, mark: String) = file.size >= from + mark.length && mark.indices.all { file[from + it] == mark[it].code.toByte() }
        if (file.size < 12) return false
        // An MP3 without a note about itself begins with its first frame: eleven bits that are set, then a version and a layer that there are.
        val second = file[1].toInt() and 0xFF
        val frame = file[0] == 0xFF.toByte() && second and 0xE0 == 0xE0 && second and 0x18 != 0x08 && second and 0x06 != 0
        return frame || at(0, "OggS") || at(0, "ID3") || at(4, "ftyp") || at(0, "RIFF") && at(8, "WAVE") || at(0, "\u001A\u0045\u00DF\u00A3")
    }

    /** Asks for that sound. Until it is there the answer is nothing. */
    const val TUNE = "window.glassengerPage?glassengerPage.tune():''"

    /** What the browser calls a page that did not come. Only its own names for that, which hold no address. */
    fun fault(said: String?): String = said?.removePrefix("net::")?.takeIf { it.length < 50 && it.startsWith("ERR_") && it.all { c -> c in 'A'..'Z' || c == '_' } } ?: "of no known name"

    /** What kind of mistake the page complains of, or null when it is of no known kind. */
    fun mishap(message: String): String? {
        INVARIANT.find(message)?.let { return "invariant ${it.groupValues[1]}" }
        REACT.find(message)?.let { return "React ${it.groupValues[1]}" }
        POLICY.find(message)?.groupValues?.get(1)?.lowercase()?.let { return "not allowed: ${it.takeIf { name -> name in POLICIES } ?: "something else"}" }
        return MISHAPS.firstOrNull { message.contains(it, ignoreCase = true) }
    }

    /** Why a call is over, where Glassenger makes a difference between them. */
    const val OVER = "Call ended"
    const val UNHEARD = "No answer"
    const val DECLINED = "Call declined"
    const val BUSY = "In another call"
    const val LOST = "The connection was lost"
    const val FAILED = "Could not connect"
    const val UNSTARTED = "The call could not be started"
    const val CHECK = "Facebook wants you to log in again"
    const val REFUSED = "Facebook did not start the call"
    const val DEAF = "Glassenger needs the microphone for calls"
    const val SHUT = "$DEAF. You can allow it in the phone's settings"

    /** How a call ended, in words, and whether the screen goes at once: there is nothing to read or to decide. */
    data class Ending(val why: String, val brief: Boolean)

    /**
     * What becomes of the screen when the other side, or Facebook, ended the call for [reason]. [rang] is how long one's own call rang over there.
     * Facebook lets it ring for about a minute, so whoever ended it much sooner said no, and wants no screen that asks whether to try again.
     */
    fun ending(reason: String?, incoming: Boolean, talked: Boolean, rang: Long): Ending = when {
        incoming && reason != UNSTARTED || talked -> Ending(OVER, brief = true)
        reason == UNHEARD || reason == DECLINED -> if (rang < PATIENT) Ending(reason, brief = true) else Ending(UNHEARD, brief = false)
        else -> Ending(reason ?: OVER, brief = reason == null)
    }

    private const val PATIENT = 40_000L

    /**
     * Whether nobody but this phone knows of a call that is over: Facebook, which tells of all others, never heard of it. [reached] is whether it may
     * have, and [offline] whether the call still waited for a network. One that was taken back right away is not worth a line.
     */
    fun neverLeft(incoming: Boolean, reached: Boolean, why: String, offline: Boolean): Boolean =
        !incoming && !reached && why != DEAF && why != SHUT && (why != OVER || offline)

    /** Whether the person is offered to call once more. Not when nothing went wrong, not after a no from Facebook or when it wants something first, and not where it would only fail again. */
    fun mayRepeat(incoming: Boolean, why: String): Boolean = !incoming && why !in listOf(OVER, DECLINED, CHECK, REFUSED, SHUT)

    private fun reason(text: String): String? = text.lines().map { it.trim().replace('\u2019', '\'') }.firstNotNullOfOrNull {
        when {
            it.equals("No answer", true) || it.equals("Không trả lời", true) || it.contains("didn't answer", true) -> UNHEARD
            it.contains("declined", true) || it.contains("đã từ chối", true) || it.contains("từ chối cuộc gọi", true) -> DECLINED
            it.contains("in another call", true) || it.contains("trong cuộc gọi khác", true) || it.contains("đang bận", true) || it.contains("on another call", true) -> BUSY
            else -> null
        }
    }

    fun length(millis: Long): String {
        val s = (millis / 1000).coerceAtLeast(0)
        return if (s < 3600) "%d:%02d".format(s / 60, s % 60) else "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    }
}
