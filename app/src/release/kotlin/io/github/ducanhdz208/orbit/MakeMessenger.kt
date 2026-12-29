package io.github.ducanhdz208.orbit

import android.content.Context
import io.github.ducanhdz208.orbit.core.AccountBook
import io.github.ducanhdz208.orbit.core.Messenger
import io.github.ducanhdz208.orbit.data.EngineMessenger
import kotlinx.coroutines.CoroutineScope

fun makeMessenger(context: Context, scope: CoroutineScope, account: String): Messenger = EngineMessenger(context, scope, account)

fun firstAccounts() = AccountBook()
