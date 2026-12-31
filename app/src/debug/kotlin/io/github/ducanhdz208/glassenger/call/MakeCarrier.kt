package io.github.ducanhdz208.glassenger.call

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import io.github.ducanhdz208.glassenger.data.Secret
import java.io.File

/**
 * Nobody is called: somebody made up answers after a few seconds. With a file of the name "trycall" the real browser works a page that
 * stands in for Facebook's, in the ways that the file names: see [Stand].
 */
fun makeCarrier(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean, room: Room?): CallCarrier =
    if (File(context.getExternalFilesDir(null), "trycall").exists()) {
        Secret(context, "login$account").write("{\"locale\":\"en_US\"}")
        CallBrowser.open(context, account, self.ifEmpty { "1" }, peer, incoming, video, room) { chat -> Stand.page(File(context.getExternalFilesDir(null), "trycall").readText().trim(), incoming, chat, video) }
    } else if (File(context.getExternalFilesDir(null), "realcall").exists()) {
        // Nobody is logged in here, so Facebook's page has to end the call by itself.
        Secret(context, "login$account").write("{\"locale\":\"en_US\"}")
        CallBrowser.open(context, account, self, peer, incoming, video, room)
    } else PretendCarrier(video)

private class PretendCarrier(video: Boolean) : CallCarrier {
    private val main = Handler(Looper.getMainLooper())
    private var now = CallPage.Reading(CallPage.Phase.OPENING, camera = video)
    private var onRead: (CallPage.Reading) -> Unit = {}

    override fun show(under: ViewGroup, onRead: (CallPage.Reading) -> Unit, onOver: (String) -> Unit) {
        this.onRead = onRead
        main.postDelayed({ tell(now.copy(phase = CallPage.Phase.CALLING, cameraReady = true, mine = now.camera)) }, 1_500)
        main.postDelayed({ tell(now.copy(phase = CallPage.Phase.TALKING, theirs = now.camera)) }, 5_000)
        under.setBackgroundColor(0xFF27506B.toInt())
    }

    private fun tell(next: CallPage.Reading) {
        now = next
        onRead(next)
    }

    override fun answer() = Unit
    override fun refuse(done: () -> Unit) = done()
    override fun camera(allowed: Boolean) = Unit
    override fun flip() = Unit
    override fun edges(top: Int, bottom: Int) = Unit
    override fun tap(what: CallPage.Tap) = when (what) {
        CallPage.Tap.MUTE -> tell(now.copy(muted = true))
        CallPage.Tap.UNMUTE -> tell(now.copy(muted = false))
        CallPage.Tap.CAMERA_ON -> tell(now.copy(camera = true, mine = true))
        CallPage.Tap.CAMERA_OFF -> tell(now.copy(camera = false, mine = false, theirs = false))
        else -> Unit
    }
    override fun stop() = main.removeCallbacksAndMessages(null)
    override fun close(last: Boolean) = Unit
}
