package com.alejobarrios.pinflow

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alejobarrios.pinflow.domain.model.AppPreferences
import com.alejobarrios.pinflow.ui.navigation.PinFlowNavGraph
import com.alejobarrios.pinflow.ui.theme.PinFlowTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single-activity host for PinFlow's Material 3 Compose UI.
 * Extends [AppCompatActivity] to support per-app language switching via [androidx.appcompat.app.AppCompatDelegate].
 */
class MainActivity : AppCompatActivity() {

    private val _pendingSharedText = MutableStateFlow<String?>(null)
    val pendingSharedText = _pendingSharedText.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            extractSharedText(intent)
        }

        val container = (application as PinFlowApplication).container

        setContent {
            val preferences by container.configRepository.appPreferencesFlow
                .collectAsStateWithLifecycle(initialValue = AppPreferences())
            val sharedText by pendingSharedText.collectAsStateWithLifecycle()

            PinFlowTheme(
                themeMode = preferences.themeMode,
                dynamicColor = preferences.dynamicColor,
            ) {
                PinFlowNavGraph(
                    container = container,
                    pendingSharedText = sharedText,
                    onSharedTextConsumed = ::consumeSharedText,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)
    }

    fun consumeSharedText() {
        _pendingSharedText.value = null
    }

    private fun extractSharedText(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!text.isNullOrBlank()) {
                _pendingSharedText.value = text
            }
        }
    }
}
