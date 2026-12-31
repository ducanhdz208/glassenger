package io.github.ducanhdz208.glassenger.core

/** Licence texts are broken into short lines for wide windows. On a phone each paragraph has to run on by itself. */
object Licences {
    fun paragraphs(text: String): List<String> =
        text.replace("\r", "").split(Regex("\n[ \t\u000c]*\n")).map { part -> part.lines().joinToString(" ") { it.trim() }.trim() }.filter { it.isNotEmpty() }
}
