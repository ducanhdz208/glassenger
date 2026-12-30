package io.github.ducanhdz208.orbit.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import io.github.ducanhdz208.orbit.orbit

/**
 * Stands in for the engine: `adb shell am broadcast -a orbit.try --es what '"ring voice"' --es chat 100200300`, with the words of `engine/calls.go`.
 * `--es call` names the call, and `--el ago` is how many milliseconds ago it happened.
 */
fun listenForTries(context: Context) {
    context.registerReceiver(
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val at = System.currentTimeMillis() - intent.getLongExtra("ago", 0)
                context.orbit.ringer.told("", intent.getStringExtra("what").orEmpty(), "${intent.getStringExtra("chat")} $at ${intent.getStringExtra("call").orEmpty()}")
            }
        },
        IntentFilter("orbit.try"), Context.RECEIVER_EXPORTED,
    )
}
