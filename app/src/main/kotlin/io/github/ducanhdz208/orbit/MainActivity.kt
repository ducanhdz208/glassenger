package io.github.ducanhdz208.orbit

import android.content.Intent
import android.os.Bundle
import io.github.ducanhdz208.orbit.notify.Bell
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.ducanhdz208.orbit.ui.Root
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            // Android wants to ask something before it installs a new version.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                orbit.updates.question.filterNotNull().collect {
                    orbit.updates.questionShown()
                    startActivity(it)
                }
            }
        }
        if (savedInstanceState == null) take(intent)
        setContent { Root() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** A notification was tapped. */
    private fun take(intent: Intent) {
        val account = intent.getStringExtra(Bell.ACCOUNT) ?: return
        val chat = intent.getStringExtra(Bell.CHAT) ?: return
        if (orbit.accounts.book.value.list.any { it.key == account }) orbit.wanted.value = Wanted(account, chat)
    }
}
