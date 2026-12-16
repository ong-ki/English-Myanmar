package com.mmeng.slangdictionary

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mmeng.slangdictionary.audio.AudioPronunciationManager
import com.mmeng.slangdictionary.audio.ConnectivityObserver
import com.mmeng.slangdictionary.data.ai.GeminiRepository
import com.mmeng.slangdictionary.data.ai.SharedPrefsGeminiSeenHistoryStore
import com.mmeng.slangdictionary.data.ai.SharedPrefsGeminiSettingsStore
import com.mmeng.slangdictionary.data.local.DictionaryDatabase
import com.mmeng.slangdictionary.data.local.MissingWordsStore
import com.mmeng.slangdictionary.data.local.SharedPrefsWordOverrideStore
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.ui.DictionaryApp
import com.mmeng.slangdictionary.ui.DictionaryViewModel
import com.mmeng.slangdictionary.ui.SplashScreen
import com.mmeng.slangdictionary.ui.theme.MmEngSlangDictionaryTheme
import com.mmeng.slangdictionary.ui.theme.ThemeMode
import com.mmeng.slangdictionary.ui.theme.ThemeSettings

class MainActivity : ComponentActivity() {

    /**
     * The audio player, speech engine and network listener must be created inside `initializer`:
     * it runs only when a new ViewModel is needed, whereas the outer lambda runs again after every
     * rotation. The ViewModel owns them and releases them in onCleared().
     */
    private val viewModel: DictionaryViewModel by viewModels {
        viewModelFactory {
            initializer {
                val db = DictionaryDatabase.getInstance(applicationContext)
                val connectivityObserver = ConnectivityObserver(applicationContext)
                val geminiSettingsStore = SharedPrefsGeminiSettingsStore(applicationContext)
                val geminiSeenHistoryStore = SharedPrefsGeminiSeenHistoryStore(applicationContext)
                val geminiRepository = GeminiRepository(
                    settingsStore = geminiSettingsStore,
                    isOnline = { connectivityObserver.isOnline.value },
                    seenHistoryStore = geminiSeenHistoryStore
                )
                DictionaryViewModel(
                    repository = DictionaryRepositoryImpl(applicationContext, db.dictionaryDao()),
                    audioManager = AudioPronunciationManager(
                        context = applicationContext,
                        isOnline = { connectivityObserver.isOnline.value },
                        geminiApiKeyProvider = { geminiSettingsStore.apiKey.value }
                    ),
                    connectivityObserver = connectivityObserver,
                    missingWordsStore = MissingWordsStore(applicationContext),
                    recentSearchDao = db.recentSearchDao(),
                    geminiSettingsStore = geminiSettingsStore,
                    geminiRepository = geminiRepository,
                    wordOverrideStore = SharedPrefsWordOverrideStore(applicationContext)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android's splash screen makes way at once: SplashScreen.kt goes on with the same picture.
        installSplashScreen().setOnExitAnimationListener { it.remove() }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // The app has its own dark theme; some phones would otherwise invert the colors again.
            window.decorView.isForceDarkAllowed = false
        }
        val themeSettings = ThemeSettings(this)
        setContent {
            val darkTheme = when (themeSettings.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Saved, so that turning the phone does not show the splash screen again.
            var isSplashVisible by rememberSaveable { mutableStateOf(true) }
            LaunchedEffect(darkTheme, isSplashVisible) {
                // Keeps the clock and battery icons readable on the chosen theme and the dark splash screen.
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme || isSplashVisible }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Lists already fade out above the navigation buttons, so no system strip is needed.
                    window.isNavigationBarContrastEnforced = false
                }
            }
            MmEngSlangDictionaryTheme(darkTheme) {
                DictionaryApp(viewModel = viewModel, themeSettings = themeSettings)
                if (isSplashVisible) {
                    SplashScreen(onFinished = { isSplashVisible = false })
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app stops audio; rotating the screen does not.
        if (!isChangingConfigurations) {
            viewModel.onAppHidden()
        }
    }
}
