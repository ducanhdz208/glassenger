package io.github.ducanhdz208.glassenger.ui.glass

import com.kyant.backdrop.Backdrop

/**
 * One colour, on which glass may lie as well. There is nothing in it to blur or to bend, so what lies on it leaves that out and looks the same: the
 * phone would do the work in every frame in which anything moves. The rim, the shadow and the motion of the glass stay.
 */
class PlainBackdrop(private val color: Backdrop) : Backdrop by color
