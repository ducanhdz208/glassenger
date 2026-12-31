package io.github.ducanhdz208.glassenger.ui.parts

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Something that was taken out of a page to be held above it, and how far it is up. The page and what is held read the same number, so
 * the one takes over from the other within one frame: told from one to the other, neither would be there for a moment, and that is a flash.
 */
@Stable
class Lift {
    var key by mutableStateOf<String?>(null)
        private set

    /** 0 in its place on the page, 1 held. */
    val rise = Animatable(0f, 0.001f)

    /** Whether it left its place. While it only begins to, the page still shows it below, until a picture in it is there too. */
    val up: Boolean get() = rise.value > LANDED

    /** Whether the page leaves the place of [other] empty. */
    fun hides(other: String): Boolean = key == other && up

    fun take(what: String) { key = what }

    companion object {
        /** So close that nobody sees a difference: less than a pixel or two. */
        const val LANDED = 0.004f
    }
}
