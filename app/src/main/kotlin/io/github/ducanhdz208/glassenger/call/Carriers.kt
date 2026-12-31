package io.github.ducanhdz208.glassenger.call

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.ViewGroup

/** Whatever carries a call: the page of Facebook, or something made up for pictures. */
interface CallCarrier {
    /** Leads nowhere any more: it failed, or was refused or ended. */
    val spent: Boolean get() = false
    /** Whether somebody's phone may have rung by it. */
    val reached: Boolean get() = true
    /** From here on it is laid out below the screen, and tells what it sees. */
    fun show(under: ViewGroup, onRead: (CallPage.Reading) -> Unit, onOver: (String) -> Unit)
    /** The call was taken, or is one's own: from now on the page may hear the microphone. */
    fun answer()
    fun refuse(done: () -> Unit)
    fun camera(allowed: Boolean)
    fun flip()
    /** How much at the top and at the bottom Glassenger draws over, in dp. */
    fun edges(top: Int, bottom: Int)
    /** Only the middle of the page is seen, in a small window that is [part] times as high as wide. 0 is all of it again. */
    fun part(part: Float) = Unit
    /** Whether the page is to go on as if it were seen while its screen is away: see [Sleepless]. */
    fun awake(on: Boolean) = Unit
    fun tap(what: CallPage.Tap)
    /** Nothing that the page plays is to be heard, or all of it again. */
    fun deafen(on: Boolean) = Unit
    /** The page's own sound of a phone that rings, once it is there. */
    fun tune(take: (ByteArray) -> Unit) = Unit
    fun stop()
    /** Tells the other side what is left to tell, and then runs [then]. A no that could not be said yet gets [longest]. */
    fun goodbye(longest: Long, then: () -> Unit) = then()
    /** [last] is whether no other line is there, so that the login goes as well. */
    fun close(last: Boolean)
}

/** What is still being taken out of the browser. The process has to stay for it, but never for long: should no word come, it goes all the same. */
class Wipes(private val longest: Long = 3_000) {
    private var open = 0
    private var until = 0L

    fun begins(now: Long) {
        open++
        until = now + longest
    }

    fun done() {
        if (open > 0) open--
    }

    fun pending(now: Long): Boolean = open > 0 && now < until
}

/** The one call of this process, and what is left of the ones before. All of it on the main thread. */
object Carriers {
    private val main = Handler(Looper.getMainLooper())
    private var over = false
    private var errand: Errand? = null
    private var early: CallCarrier? = null // opened before anybody called
    private val going = LinkedHashSet<CallCarrier>() // say goodbye to the other side, while the next call may be there already
    var current: CallCarrier? = null
        private set
    var taken = false
    val wipes = Wipes()

    private val busy get() = current != null || going.isNotEmpty() || CallActivity.current != null

    /** Opens the line of a call that somebody may be about to make. Whatever rings or goes on is left alone. */
    fun prepare(context: Context, callee: Callee) {
        if (taken || CallActivity.current != null || current?.spent == false) return
        early = open(context, callee.account, callee.self, callee.peer, incoming = false, callee.video)
    }

    /** Nobody called on the line that was prepared, or somebody did and holds it now. */
    fun forget(context: Context) {
        val line = early
        early = null
        if (line != null && line === current && !taken) drop(line)
        leave(context)
    }

    /** The line that already rings or was prepared, or a new one. A ring may name its [room]. Null when somebody talks on the one there is, or when the phone has none to give. */
    fun open(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean, room: Room? = null): CallCarrier? {
        val next = Errand(account, peer, incoming, video && !incoming) // a ring is one ring, whatever it is said to be
        val was = errand
        current?.let { there ->
            when (was?.fate(next, over || there.spent, taken)) {
                Errand.Fate.USED -> return there
                Errand.Fate.BUSY -> return null
                // The last call may still be saying goodbye. It does so beside the next one, which does not wait.
                else -> drop(there, if (was?.peer == peer) 0 else LONGEST)
            }
        }
        errand = next
        return runCatching { makeCarrier(context.applicationContext, account, self, peer, incoming, video, room) }
            .onFailure { CallReceiver.note(context, "no line, ${it.javaClass.simpleName}") }.getOrNull()?.also { current = it }
    }

    /** Lets go of [line], which says goodbye by itself. A no to a call is given [longest] to be told. */
    fun drop(line: CallCarrier, longest: Long = LONGEST) {
        if (current === line) {
            current = null
            over = false
            taken = false
        }
        if (!going.add(line)) return
        line.goodbye(longest) {
            going -= line
            line.close(last = current == null && going.isEmpty())
        }
    }

    /** A screen, a ring or a page that was prepared is gone. Once nothing at all is left the process goes, with everything in it. */
    fun leave(context: Context) {
        val app = context.applicationContext
        main.removeCallbacksAndMessages(null)
        main.postDelayed({
            if (going.isNotEmpty() || wipes.pending(SystemClock.elapsedRealtime())) leave(app) else if (!busy) {
                CallReceiver.done(app)
                // Where nobody hears that, it goes by itself.
                main.postDelayed({ if (!busy) Process.killProcess(Process.myPid()) }, UNHEARD)
            }
        }, LINGERS)
    }

    private const val LINGERS = 700L // the screen is still on its way out
    private const val UNHEARD = 6_000L
    private const val LONGEST = 12_000L
}
