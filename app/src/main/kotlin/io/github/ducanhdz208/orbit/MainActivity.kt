package io.github.ducanhdz208.orbit

import android.os.Bundle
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
        setContent { Root() }
    }

    override fun onStart() {
        super.onStart()
        orbit.shown()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) orbit.left()
    }
}
