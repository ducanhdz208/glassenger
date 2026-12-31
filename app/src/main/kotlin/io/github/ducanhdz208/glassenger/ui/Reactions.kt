package io.github.ducanhdz208.glassenger.ui

/** Messenger writes some emoji with and some without the sign that asks for colour. */
fun sameEmoji(a: String, b: String): Boolean = a.replace("\uFE0F", "") == b.replace("\uFE0F", "")

/** Adds the colour variation selector when Messenger returns a text-default emoji like bare ❤ (which Android otherwise draws black). */
fun colorEmoji(emoji: String): String = when (emoji) {
    "\u2764", "\u2665" -> "\u2764\uFE0F"
    "\u2763", "\u263A", "\u2639", "\u270C", "\u261D", "\u2600", "\u2708", "\u2744" -> "$emoji\uFE0F"
    else -> emoji
}
