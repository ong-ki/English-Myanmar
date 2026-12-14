import settingsGradle from '../../android/settings.gradle.kts?raw';
import rootBuildGradle from '../../android/build.gradle.kts?raw';
import appBuildGradle from '../../android/app/build.gradle.kts?raw';
import localPropertiesExample from '../../android/local.properties.example?raw';
import androidManifest from '../../android/app/src/main/AndroidManifest.xml?raw';
import dictionaryModelsKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/domain/model/DictionaryModels.kt?raw';
import dictionaryRepositoryKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/domain/repository/DictionaryRepository.kt?raw';
import searchSimilarityKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/domain/SearchSimilarity.kt?raw';
import dictionaryEntityKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/data/local/DictionaryEntity.kt?raw';
import dictionaryDaoKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/data/local/DictionaryDao.kt?raw';
import dictionaryDatabaseKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/data/local/DictionaryDatabase.kt?raw';
import dictionaryRepositoryImplKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/data/repository/DictionaryRepositoryImpl.kt?raw';
import audioPronunciationManagerKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/audio/AudioPronunciationManager.kt?raw';
import connectivityObserverKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/audio/ConnectivityObserver.kt?raw';
import freeDictionaryClientKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/audio/FreeDictionaryClient.kt?raw';
import voiceProviderKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/audio/VoiceProvider.kt?raw';
import typographyKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/ui/theme/Typography.kt?raw';
import themeKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/ui/theme/Theme.kt?raw';
import dictionaryViewModelKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/ui/DictionaryViewModel.kt?raw';
import dictionaryScreenKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/ui/DictionaryScreen.kt?raw';
import homeSearchScreenKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/ui/HomeSearchScreen.kt?raw';
import wordDetailScreenKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/ui/WordDetailScreen.kt?raw';
import mainActivityKt from '../../android/app/src/main/java/com/mmeng/slangdictionary/MainActivity.kt?raw';
import dictionarySeedAsset from '../../android/app/src/main/assets/dictionary_seed.json?raw';

export interface AndroidProjectFile {
  id: string;
  name: string;
  path: string;
  pkg: 'domain' | 'data' | 'audio' | 'ui' | 'config';
  summary: string;
  content: string;
}

export const ANDROID_PROJECT_FILES: AndroidProjectFile[] = [
  {
    id: 'domain-models',
    name: 'DictionaryModels.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/domain/model/DictionaryModels.kt',
    pkg: 'domain',
    summary: 'Serializable DictionaryEntry, SlangItem, and ExampleSentence domain models.',
    content: dictionaryModelsKt,
  },
  {
    id: 'domain-repo',
    name: 'DictionaryRepository.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/domain/repository/DictionaryRepository.kt',
    pkg: 'domain',
    summary: 'Reactive Flow repository contract for observing, searching, and persisting bookmarks.',
    content: dictionaryRepositoryKt,
  },
  {
    id: 'domain-similarity',
    name: 'SearchSimilarity.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/domain/SearchSimilarity.kt',
    pkg: 'domain',
    summary: 'Levenshtein + bigram fuzzy matcher suggesting similar words on no-match searches.',
    content: searchSimilarityKt,
  },
  {
    id: 'data-entity',
    name: 'DictionaryEntity.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/data/local/DictionaryEntity.kt',
    pkg: 'data',
    summary: 'Room @Entity indexed on burmeseWord & englishWord with persisted isBookmarked flag.',
    content: dictionaryEntityKt,
  },
  {
    id: 'data-dao',
    name: 'DictionaryDao.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/data/local/DictionaryDao.kt',
    pkg: 'data',
    summary: 'Room DAO with ranked search, observeBookmarked(), and setBookmarked() queries.',
    content: dictionaryDaoKt,
  },
  {
    id: 'data-db',
    name: 'DictionaryDatabase.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/data/local/DictionaryDatabase.kt',
    pkg: 'data',
    summary: 'RoomDatabase v2 with MIGRATION_1_2 and 20-entry JSON asset seeding.',
    content: dictionaryDatabaseKt,
  },
  {
    id: 'data-repo-impl',
    name: 'DictionaryRepositoryImpl.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/data/repository/DictionaryRepositoryImpl.kt',
    pkg: 'data',
    summary: 'Repository implementation persisting bookmarks and mapping Room entities to domain models.',
    content: dictionaryRepositoryImplKt,
  },
  {
    id: 'audio-manager',
    name: 'AudioPronunciationManager.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/audio/AudioPronunciationManager.kt',
    pkg: 'audio',
    summary: 'Media3 ExoPlayer audio manager with Free Dictionary caching, Neural VoiceProvider, and offline fallback.',
    content: audioPronunciationManagerKt,
  },
  {
    id: 'audio-connectivity',
    name: 'ConnectivityObserver.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/audio/ConnectivityObserver.kt',
    pkg: 'audio',
    summary: 'Reactive ConnectivityManager network observer driving offline mode indicators.',
    content: connectivityObserverKt,
  },
  {
    id: 'audio-free-dict',
    name: 'FreeDictionaryClient.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/audio/FreeDictionaryClient.kt',
    pkg: 'audio',
    summary: 'Free Dictionary API client prioritizing US/UK human MP3s and caching files in cacheDir.',
    content: freeDictionaryClientKt,
  },
  {
    id: 'audio-voice-provider',
    name: 'VoiceProvider.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/audio/VoiceProvider.kt',
    pkg: 'audio',
    summary: 'Pluggable Neural TTS interface with ElevenLabs and Google Cloud Neural2 implementations.',
    content: voiceProviderKt,
  },
  {
    id: 'ui-viewmodel',
    name: 'DictionaryViewModel.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/ui/DictionaryViewModel.kt',
    pkg: 'ui',
    summary: 'MVVM StateFlow ViewModel exposing search, bookmarks, and AudioPlaybackState.',
    content: dictionaryViewModelKt,
  },
  {
    id: 'ui-home-search',
    name: 'HomeSearchScreen.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/ui/HomeSearchScreen.kt',
    pkg: 'ui',
    summary: 'Home / Search screen with Burmese Unicode search, live suggestions, Recent Searches, and Bookmarks.',
    content: homeSearchScreenKt,
  },
  {
    id: 'ui-word-detail',
    name: 'WordDetailScreen.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/ui/WordDetailScreen.kt',
    pkg: 'ui',
    summary: 'Word Detail screen with Play Audio spinner/waveform, Meaning & Usage, Slang cards, and Practical Sentences.',
    content: wordDetailScreenKt,
  },
  {
    id: 'ui-screen',
    name: 'DictionaryScreen.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/ui/DictionaryScreen.kt',
    pkg: 'ui',
    summary: 'Compose router connecting HomeSearchScreen and WordDetailScreen to DictionaryViewModel.',
    content: dictionaryScreenKt,
  },
  {
    id: 'ui-typography',
    name: 'Typography.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/ui/theme/Typography.kt',
    pkg: 'ui',
    summary: 'Material 3 Burmese typography scale enforcing 1.6x line height and zero clipping.',
    content: typographyKt,
  },
  {
    id: 'ui-theme',
    name: 'Theme.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/ui/theme/Theme.kt',
    pkg: 'ui',
    summary: 'Material 3 Ink & Jade color scheme for light daylight legibility.',
    content: themeKt,
  },
  {
    id: 'main-activity',
    name: 'MainActivity.kt',
    path: 'app/src/main/java/com/mmeng/slangdictionary/MainActivity.kt',
    pkg: 'ui',
    summary: 'Entry point wiring Room, Repository, Media3 AudioPronunciationManager, and Compose ViewModel.',
    content: mainActivityKt,
  },
  {
    id: 'app-gradle',
    name: 'app/build.gradle.kts',
    path: 'app/build.gradle.kts',
    pkg: 'config',
    summary: 'Module Gradle config with Media3 ExoPlayer, OkHttp, Room KSP, Compose Material 3, and local.properties BuildConfig.',
    content: appBuildGradle,
  },
  {
    id: 'local-properties',
    name: 'local.properties.example',
    path: 'local.properties.example',
    pkg: 'config',
    summary: 'Template for storing optional NEURAL_TTS_API_KEY and NEURAL_TTS_PROVIDER locally.',
    content: localPropertiesExample,
  },
  {
    id: 'root-gradle',
    name: 'build.gradle.kts',
    path: 'build.gradle.kts',
    pkg: 'config',
    summary: 'Top-level Gradle plugins configuration.',
    content: rootBuildGradle,
  },
  {
    id: 'settings-gradle',
    name: 'settings.gradle.kts',
    path: 'settings.gradle.kts',
    pkg: 'config',
    summary: 'Project settings and repositories for MM-Eng Slang Dictionary.',
    content: settingsGradle,
  },
  {
    id: 'manifest',
    name: 'AndroidManifest.xml',
    path: 'app/src/main/AndroidManifest.xml',
    pkg: 'config',
    summary: 'App manifest declaring MainActivity, INTERNET, and ACCESS_NETWORK_STATE permissions.',
    content: androidManifest,
  },
  {
    id: 'seed-json',
    name: 'dictionary_seed.json',
    path: 'app/src/main/assets/dictionary_seed.json',
    pkg: 'config',
    summary: 'Pre-populated 20-entry JSON asset loaded into Room on first run.',
    content: dictionarySeedAsset,
  },
];
