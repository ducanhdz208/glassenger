package io.github.ducanhdz208.glassenger.core

import io.github.ducanhdz208.glassenger.Settings
import kotlinx.serialization.Serializable

/** What one account does differently from the others. Null means as for all of them. */
@Serializable
data class OwnSettings(val active: Boolean? = null, val receipts: Boolean? = null, val notify: Boolean? = null) {
    val none: Boolean get() = active == null && receipts == null && notify == null
}

/** What holds for one account: others see when it is active, they learn what it has read, and its messages are announced. */
data class Choices(val active: Boolean, val receipts: Boolean, val notify: Boolean)

fun Settings.of(account: String): Choices {
    val one = own[account] ?: OwnSettings()
    return Choices(one.active ?: active, one.receipts ?: receipts, one.notify ?: notify)
}

/** The settings with [choice] for one account. What is as for all of them is not kept, so that it goes on following them. */
fun Settings.choosing(account: String, choice: Choices): Settings {
    val one = OwnSettings(choice.active.takeIf { it != active }, choice.receipts.takeIf { it != receipts }, choice.notify.takeIf { it != notify })
    return copy(own = if (one.none) own - account else own + (account to one))
}
