package io.github.ducanhdz208.glassenger

import android.content.Context
import io.github.ducanhdz208.glassenger.core.AccountBook
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.data.EngineMessenger
import kotlinx.coroutines.CoroutineScope

fun makeMessenger(context: Context, scope: CoroutineScope, account: String): Messenger = EngineMessenger(context, scope, account)

fun firstAccounts() = AccountBook()
