package io.github.ducanhdz208.glassenger.call

import android.content.Context

fun makeCarrier(context: Context, account: String, self: String, peer: String, incoming: Boolean, video: Boolean, room: Room?): CallCarrier = CallBrowser.open(context, account, self, peer, incoming, video, room)
