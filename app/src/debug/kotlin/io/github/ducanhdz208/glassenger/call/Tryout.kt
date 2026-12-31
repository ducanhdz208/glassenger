package io.github.ducanhdz208.glassenger.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.Looper
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.sendPickedMedia
import io.github.ducanhdz208.glassenger.ui.sendPictures
import java.io.File

/**
 * Stands in for the engine: `adb shell am broadcast -a glassenger.try --es what '"ring voice"' --es chat 100200300`, with the words of `engine/calls.go`.
 * `--es call` names the call, `--el ago` is how many milliseconds ago it happened, and with `--ez room true` it says in which room.
 */
fun listenForTries(context: Context) {
    context.registerReceiver(
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val at = System.currentTimeMillis() - intent.getLongExtra("ago", 0)
                context.glassenger.ringer.told("", intent.getStringExtra("what").orEmpty(), "${intent.getStringExtra("chat")} $at ${intent.getStringExtra("call").orEmpty()}" + if (intent.getBooleanExtra("room", false)) "\n1234567890123456 GANhYmMoEGFiY2RlZmdoaWprbG1ub3AW" else "")
            }
        },
        IntentFilter("glassenger.try"), Context.RECEIVER_EXPORTED,
    )
    // `adb shell am broadcast -a glassenger.send --es chat 100200300 --es files a.jpg,b.jpg` sends files of the files folder, and `--ez early true` chooses them two seconds before.
    context.registerReceiver(
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val files = intent.getStringExtra("files").orEmpty().split(',').map { Uri.fromFile(File(context.getExternalFilesDir(null), it)) }
                val chat = intent.getStringExtra("chat").orEmpty()
                if (files.any { it.path.orEmpty().endsWith(".mp4") }) return files.forEach { sendPickedMedia(context, chat, it) }
                if (intent.getBooleanExtra("early", false)) context.glassenger.prepared.keep("try", files)
                Handler(Looper.getMainLooper()).postDelayed({
                    context.glassenger.note("try: sends ${files.size} pictures")
                    sendPictures(context, chat, files, "", key = "try")
                }, if (intent.getBooleanExtra("early", false)) 2_000 else 0)
            }
        },
        IntentFilter("glassenger.send"), Context.RECEIVER_EXPORTED,
    )
}
