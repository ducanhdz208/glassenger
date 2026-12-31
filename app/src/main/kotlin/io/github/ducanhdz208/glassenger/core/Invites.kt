package io.github.ducanhdz208.glassenger.core

/** The links by which one gets into a group. */
object Invites {
    private val group = Regex("(?i)https?://(?:www\\.)?(?:m\\.me|messenger\\.com)/j/[A-Za-z0-9_-]+/?(?:[?#].*)?")

    fun isGroupLink(link: String): Boolean = group.matches(link.trim())
}
