package com.mmeng.slangdictionary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mmeng.slangdictionary.audio.AudioPronunciationManager
import com.mmeng.slangdictionary.audio.ConnectivityObserver
import com.mmeng.slangdictionary.audio.VoiceProviderFactory
import com.mmeng.slangdictionary.data.local.DictionaryDatabase
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.ui.DictionaryApp
import com.mmeng.slangdictionary.ui.DictionaryViewModel
import com.mmeng.slangdictionary.ui.theme.MmEngSlangDictionaryTheme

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
                val voiceProvider = VoiceProviderFactory.createFromBuildConfig(
                    provider = BuildConfig.NEURAL_TTS_PROVIDER,
                    apiKey = BuildConfig.NEURAL_TTS_API_KEY
                )
                DictionaryViewModel(
                    repository = DictionaryRepositoryImpl(applicationContext, db.dictionaryDao()),
                    audioManager = AudioPronunciationManager(applicationContext, voiceProvider),
                    connectivityObserver = ConnectivityObserver(applicationContext)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MmEngSlangDictionaryTheme {
                DictionaryApp(viewModel = viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app stops audio; rotating the screen does not.
        if (!isChangingConfigurations) {
            viewModel.stopPronunciation()
        }
    }
}
