package io.github.ducanhdz208.orbit.call

import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Facebook's own call page, which carries a call behind Orbit's screen: its address, the scripts that read it and work its
 * buttons, and what a reading means. The page sets up, encrypts and ends the call. It is asked for in English, because its
 * buttons are known by their labels only.
 *
 * How the page is opened and worked, and how it is made to ring, is taken from Pigeon (github.com/DavidScann/pigeon, AGPL).
 */
object CallPage {
    const val HOME = "https://www.facebook.com/"

    /** In the order of a call. */
    enum class Phase { OPENING, CALLING, TALKING, ENDED }

    enum class Tap(val label: String, val asked: Boolean = false) {
        START("(start|join) call|bắt đầu cuộc gọi|tham gia cuộc gọi"),
        END("(end|leave) call|kết thúc cuộc gọi|rời khỏi cuộc gọi"),
        MUTE("mute mic.*|tắt tiếng mic.*"),
        UNMUTE("unmute mic.*|bật tiếng mic.*"),
        CAMERA_ON("turn on video|bật video|bật camera"),
        CAMERA_OFF("turn off video|tắt video|tắt camera"),
        ACCEPT("accept|chấp nhận|trả lời", true),
        DECLINE("decline|từ chối", true),
    }

    /** What the page shows. */
    data class Reading(
        val phase: Phase, val start: Boolean = false, val login: Boolean = false, val muted: Boolean = false, val reason: String? = null, val rings: Boolean = false,
        val camera: Boolean = false, val cameraReady: Boolean = false, val theirs: Boolean = false, val mine: Boolean = false,
    )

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

    /**
     * A page of our own at Facebook's address that goes on to the call. Messenger notes that a call is encrypted before it opens
     * one, and the server refuses a call of which the page knows nothing.
     */
    fun begins(
        peer: String, video: Boolean, call: Long = 1 + (random.nextLong() ushr 11), nonce: String = newNonce(),
    ): String {
        require(isAccount(peer))
        val url = HOME + "groupcall/ROOM:/?call_id=$call&has_video=$video&initialize_video=$video&is_e2ee_mandated=true&nonce=$nonce" +
            "&peer_id=$peer&referrer_context=zenon_precall&thread_type=15&use_joining_context=true&users_to_ring%5B0%5D=$peer&locale=en_US"
        return "<!DOCTYPE html><body bgcolor=black><script>${seedE2ee(nonce)};location.replace('$url')</script>"
    }

    /** Messenger's own page, where a call rings. It answers, and opens the call page itself in a second window. */
    fun rings(peer: String): String {
        require(isAccount(peer))
        return HOME + "messages/e2ee/t/$peer/?locale=en_US"
    }

    /** Once in each page: remembers its connections, whose state no language changes. */
    const val WATCH = "(function(){if(window.orbitCalls)return;var all=window.orbitCalls=[],Own=window.RTCPeerConnection;" +
        "if(!Own)return;var Kept=function(a,b){var c=new Own(a,b);all.push(c);return c};" +
        "Kept.prototype=Own.prototype;Object.setPrototypeOf(Kept,Own);window.RTCPeerConnection=Kept})()"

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
            "window.heard=btoa(t.slice(0,7)+String.fromCharCode(b[7]&127)+t.slice(8));s.close()}})()</script>"
    }

    const val HEARD = "window.heard||''"

    /** In [rings] before its own scripts: finds its connection, so that what was heard can be handed on. */
    const val HEARS = "(function(){if(window.orbitRing)return;var Own=window.WebSocket,at=null,ready=false,had=false,kept='';" +
        "if(!Own)return;var give=function(){if(!kept||!ready||had)return;had=true;" +
        "at.dispatchEvent(new MessageEvent('message',{data:Uint8Array.from(atob(kept),function(c){return c.charCodeAt(0)}).buffer}))};" +
        "window.orbitRing=function(ring){kept=ring;give()};" +
        "window.WebSocket=new Proxy(Own,{construct:function(t,a){var s=new t(a[0],...a.slice(1));" +
        "if(String(a[0]).indexOf('/ws/rpsignaling')>0){at=s;ready=false;var n=0;s.addEventListener('message',function(e){" +
        "if(e.data&&e.data.byteLength>1000)had=true;" +
        "if(++n===2){ready=true;setTimeout(give,100)}})}return s}})})()"

    private val sound = Regex("\"[A-Za-z0-9+/]{100,}={0,2}\"")

    /** Hands on what [HEARD] gave, or null when that was nothing. */
    fun handOn(heard: String?): String? = heard?.takeIf { sound.matches(it) }?.let { "window.orbitRing&&window.orbitRing($it)" }

    private const val BUTTONS = "var b=[].slice.call(document.querySelectorAll('[role=button],button'))," +
        "f=function(r){return b.find(function(e){return r.test((e.getAttribute('aria-label')||e.innerText||'').trim())})}," +
        // Only those of a question: a chat of its own can have "Accept" too.
        "r=function(x){return b.find(function(e){return e.closest('[role=dialog],[role=alertdialog]')" +
        "&&x.test((e.getAttribute('aria-label')||e.innerText||'').trim())})};"

    const val LOOK = "(function(){" + BUTTONS +
        "return{start:!!f(/^((start|join) call|bắt đầu cuộc gọi|tham gia cuộc gọi)$/i)," +
        "end:!!f(/^((end|leave) call|kết thúc cuộc gọi|rời khỏi cuộc gọi)$/i)," +
        "login:!!document.querySelector('input[type=password]')," +
        "redial:!!f(/^(redial|gọi lại)$/i)," +
        "muted:!!f(/^(unmute mic.*|bật tiếng mic.*)$/i)," +
        "camera:!!f(/^(turn off video|tắt video|tắt camera)$/i)," +
        "cameraReady:!!f(/^(turn on video|bật video|bật camera)$/i)," +
        "rings:!!r(/^(accept|chấp nhận|trả lời)$/i)," +
        "on:(window.orbitCalls||[]).some(function(c){return c.connectionState==='connected'})," +
        "text:document.body?document.body.innerText.slice(0,400):'',video:window.orbitVideo?orbitVideo.look():{}}})()"

    fun tap(what: Tap): String = "(function(){" + BUTTONS + "var e=${if (what.asked) "r" else "f"}(/^(${what.label})$/i);if(e)e.click();return !!e})()"

    /** [was] is the phase so far: a call that has begun is never opening again. */
    fun read(json: String?, was: Phase): Reading {
        val page = try {
            JSONObject(json ?: return Reading(was))
        } catch (_: JSONException) {
            return Reading(was)
        }
        val muted = page.optBoolean("muted")
        if (was == Phase.ENDED || page.optBoolean("redial")) {
            val reason = reason(page.optString("text"))
            return Reading(Phase.ENDED, muted = muted, reason = reason ?: "The call could not be started".takeIf { was == Phase.OPENING })
        }
        val on = page.optBoolean("end")
        val video = page.optJSONObject("video")
        return Reading(
            if (!on) was else if (page.optBoolean("on") || was == Phase.TALKING) Phase.TALKING else Phase.CALLING,
            start = !on && was == Phase.OPENING && page.optBoolean("start"), login = page.optBoolean("login"), muted = muted, rings = !on && page.optBoolean("rings"),
            camera = page.optBoolean("camera"), cameraReady = page.optBoolean("cameraReady"), theirs = video?.optBoolean("theirs") == true, mine = video?.optBoolean("mine") == true,
        )
    }

    private fun reason(text: String): String? = text.lines().map { it.trim() }.firstNotNullOfOrNull {
        when {
            it.equals("No answer", true) || it.equals("Không trả lời", true) -> "No answer"
            it.contains("in another call", true) || it.contains("trong cuộc gọi khác", true) || it.contains("đang bận", true) -> "In another call"
            else -> null
        }
    }

    fun length(millis: Long): String {
        val s = (millis / 1000).coerceAtLeast(0)
        return if (s < 3600) "%d:%02d".format(s / 60, s % 60) else "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    }
}
