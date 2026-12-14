package com.mmeng.slangdictionary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.mmeng.slangdictionary.audio.AudioPronunciationManager
import com.mmeng.slangdictionary.audio.ConnectivityObserver
import com.mmeng.slangdictionary.audio.VoiceProviderFactory
import com.mmeng.slangdictionary.data.local.DictionaryDatabase
import com.mmeng.slangdictionary.data.repository.DictionaryRepositoryImpl
import com.mmeng.slangdictionary.ui.DictionaryApp
import com.mmeng.slangdictionary.ui.DictionaryViewModel
import com.mmeng.slangdictionary.ui.theme.MmEngSlangDictionaryTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DictionaryViewModel by viewModels {
        val db = DictionaryDatabase.getInstance(applicationContext)
        val repository = DictionaryRepositoryImpl(applicationContext, db.dictionaryDao())
        val voiceProvider = VoiceProviderFactory.createFromBuildConfig(
            provider = BuildConfig.NEURAL_TTS_PROVIDER,
            apiKey = BuildConfig.NEURAL_TTS_API_KEY
        )
        val audioManager = AudioPronunciationManager(applicationContext, voiceProvider)
        val connectivityObserver = ConnectivityObserver(applicationContext)
        DictionaryViewModel.Factory(repository, audioManager, connectivityObserver)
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
}
