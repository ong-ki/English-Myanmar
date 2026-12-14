import {
  extractSingleWordCandidate,
  fetchFreeDictionaryAudio,
} from './freeDictionaryResolver';
import { selectBestOfflineVoice, VoiceProvider } from './voiceProvider';

export type AudioPlaybackStatus = 'idle' | 'loading' | 'playing' | 'error';

export type AudioSourceKind =
  | 'direct-mp3'
  | 'human-mp3'
  | 'cached-mp3'
  | 'neural-tts'
  | 'offline-fallback';

export interface AudioPlaybackState {
  activeKey: string | null;
  status: AudioPlaybackStatus;
  source: AudioSourceKind | null;
  sourceLabel: string | null;
  errorMessage: string | null;
}

export interface PlayPronunciationOptions {
  key: string;
  text: string;
  kind: 'word' | 'slang' | 'sentence';
  audioUrl?: string | null;
  rate?: number;
}

const CACHE_NAME = 'mm-eng-pronunciation-mp3-v1';

interface CachedMediaRecord {
  blobUrl: string;
  accentLabel: string;
}

export interface AudioEnvironment {
  fetchImpl?: typeof fetch;
  voiceProvider?: VoiceProvider | null;
  playUrl?: (url: string, rate: number) => Promise<void>;
  speakOffline?: (text: string, rate: number) => Promise<void>;
  stopPlayback?: () => void;
  isOnline?: () => boolean;
}

export class AudioPronunciationManager {
  private readonly memoryCache = new Map<string, CachedMediaRecord>();
  private readonly listeners = new Set<(state: AudioPlaybackState) => void>();
  private activeAudioElement: HTMLAudioElement | null = null;
  private playbackToken = 0;

  private state: AudioPlaybackState = {
    activeKey: null,
    status: 'idle',
    source: null,
    sourceLabel: null,
    errorMessage: null,
  };

  private readonly fetchImpl: typeof fetch;
  private readonly voiceProvider: VoiceProvider | null;
  private readonly customPlayUrl?: (url: string, rate: number) => Promise<void>;
  private readonly customSpeakOffline?: (text: string, rate: number) => Promise<void>;
  private readonly customStop?: () => void;
  private readonly isOnlineFn: () => boolean;

  constructor(env: AudioEnvironment = {}) {
    this.fetchImpl = env.fetchImpl ?? ((...args) => fetch(...args));
    this.voiceProvider = env.voiceProvider ?? null;
    this.customPlayUrl = env.playUrl;
    this.customSpeakOffline = env.speakOffline;
    this.customStop = env.stopPlayback;
    this.isOnlineFn =
      env.isOnline ??
      (() => (typeof navigator === 'undefined' ? true : navigator.onLine !== false));
  }

  getState(): AudioPlaybackState {
    return this.state;
  }

  subscribe(listener: (state: AudioPlaybackState) => void): () => void {
    this.listeners.add(listener);
    listener(this.state);
    return () => {
      this.listeners.delete(listener);
    };
  }

  private emit(next: AudioPlaybackState): void {
    this.state = next;
    for (const listener of this.listeners) {
      listener(next);
    }
  }

  stop(): void {
    this.playbackToken += 1;
    this.customStop?.();

    if (this.activeAudioElement) {
      this.activeAudioElement.pause();
      this.activeAudioElement.currentTime = 0;
      this.activeAudioElement = null;
    }

    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      window.speechSynthesis.cancel();
    }

    if (this.state.status !== 'idle' || this.state.activeKey !== null) {
      this.emit({
        activeKey: null,
        status: 'idle',
        source: null,
        sourceLabel: null,
        errorMessage: null,
      });
    }
  }

  clearError(): void {
    if (this.state.errorMessage) {
      this.emit({
        ...this.state,
        status: this.state.status === 'error' ? 'idle' : this.state.status,
        errorMessage: null,
      });
    }
  }

  async play(options: PlayPronunciationOptions): Promise<void> {
    if (
      this.state.activeKey === options.key &&
      (this.state.status === 'playing' || this.state.status === 'loading')
    ) {
      this.stop();
      return;
    }

    this.stop();
    const token = ++this.playbackToken;
    const rate = options.rate ?? 1.0;

    this.emit({
      activeKey: options.key,
      status: 'loading',
      source: null,
      sourceLabel: 'Loading audio...',
      errorMessage: null,
    });

    try {
      // 1. Direct human MP3 URL attached to the entry (if provided)
      if (options.audioUrl) {
        const cached = await this.getOrCacheRemoteAudio(
          `direct:${options.audioUrl}`,
          options.audioUrl,
          'Human audio'
        );
        if (token !== this.playbackToken) return;
        if (cached) {
          await this.playResolvedUrl(
            token,
            options.key,
            cached.blobUrl,
            rate,
            cached.fromCache ? 'cached-mp3' : 'direct-mp3',
            cached.fromCache ? 'Cached human audio' : 'Human audio'
          );
          return;
        }
      }

      // 2. Single English word lookup via Free Dictionary API (US/UK native MP3) + local cache
      const lookupWord = extractSingleWordCandidate(
        options.text,
        options.kind === 'word'
      );

      if (lookupWord) {
        const cacheKey = `word:${lookupWord}`;
        const existingMem = this.memoryCache.get(cacheKey);
        if (existingMem) {
          if (token !== this.playbackToken) return;
          await this.playResolvedUrl(
            token,
            options.key,
            existingMem.blobUrl,
            rate,
            'cached-mp3',
            `Cached ${existingMem.accentLabel} MP3`
          );
          return;
        }

        const persistentCached = await this.readFromBrowserCache(cacheKey);
        if (persistentCached) {
          if (token !== this.playbackToken) return;
          this.memoryCache.set(cacheKey, persistentCached);
          await this.playResolvedUrl(
            token,
            options.key,
            persistentCached.blobUrl,
            rate,
            'cached-mp3',
            `Cached ${persistentCached.accentLabel} MP3`
          );
          return;
        }

        if (this.isOnlineFn()) {
          const resolved = await fetchFreeDictionaryAudio(lookupWord, this.fetchImpl);
          if (token !== this.playbackToken) return;

          if (resolved) {
            const downloaded = await this.getOrCacheRemoteAudio(
              cacheKey,
              resolved.audioUrl,
              resolved.accent
            );
            if (token !== this.playbackToken) return;

            if (downloaded) {
              await this.playResolvedUrl(
                token,
                options.key,
                downloaded.blobUrl,
                rate,
                downloaded.fromCache ? 'cached-mp3' : 'human-mp3',
                downloaded.fromCache
                  ? `Cached ${resolved.accent} MP3`
                  : `${resolved.accent} human MP3`
              );
              return;
            }
          }
        }
      }

      // 3. Practical sentences & multi-word slang phrases via pluggable Neural VoiceProvider
      if (this.voiceProvider?.isConfigured() && this.isOnlineFn()) {
        const neuralCacheKey = `neural:${options.text.trim().toLowerCase()}`;
        const cachedNeural = this.memoryCache.get(neuralCacheKey);
        if (cachedNeural) {
          if (token !== this.playbackToken) return;
          await this.playResolvedUrl(
            token,
            options.key,
            cachedNeural.blobUrl,
            rate,
            'cached-mp3',
            `Cached ${this.voiceProvider.displayName}`
          );
          return;
        }

        const synthesis = await this.voiceProvider.synthesize({
          text: options.text,
          rate,
          lang: 'en-US',
        });
        if (token !== this.playbackToken) return;

        if (synthesis?.audioBlob && typeof URL !== 'undefined') {
          const blobUrl = URL.createObjectURL(synthesis.audioBlob);
          this.memoryCache.set(neuralCacheKey, {
            blobUrl,
            accentLabel: synthesis.providerName,
          });
          await this.playResolvedUrl(
            token,
            options.key,
            blobUrl,
            rate,
            'neural-tts',
            synthesis.providerName
          );
          return;
        } else if (synthesis?.audioUrl) {
          await this.playResolvedUrl(
            token,
            options.key,
            synthesis.audioUrl,
            rate,
            'neural-tts',
            synthesis.providerName
          );
          return;
        }
      }

      // 4. Lightweight offline / enhanced fallback voice (with subtle indicator)
      if (token !== this.playbackToken) return;
      const fallbackLabel = this.isOnlineFn()
        ? 'Enhanced device voice'
        : 'Offline voice fallback';

      this.emit({
        activeKey: options.key,
        status: 'playing',
        source: 'offline-fallback',
        sourceLabel: fallbackLabel,
        errorMessage: null,
      });

      if (this.customSpeakOffline) {
        await this.customSpeakOffline(options.text, rate);
      } else {
        await this.speakWithEnhancedFallback(options.text, rate, token);
      }

      if (token === this.playbackToken) {
        this.emit({
          activeKey: null,
          status: 'idle',
          source: null,
          sourceLabel: null,
          errorMessage: null,
        });
      }
    } catch {
      if (token !== this.playbackToken) return;
      this.emit({
        activeKey: options.key,
        status: 'error',
        source: null,
        sourceLabel: null,
        errorMessage: 'Unable to play audio right now. Please try again.',
      });
    }
  }

  private async playResolvedUrl(
    token: number,
    key: string,
    url: string,
    rate: number,
    source: AudioSourceKind,
    sourceLabel: string
  ): Promise<void> {
    this.emit({
      activeKey: key,
      status: 'playing',
      source,
      sourceLabel,
      errorMessage: null,
    });

    if (this.customPlayUrl) {
      await this.customPlayUrl(url, rate);
    } else {
      await this.playHtmlAudio(url, rate, token);
    }

    if (token === this.playbackToken) {
      this.emit({
        activeKey: null,
        status: 'idle',
        source: null,
        sourceLabel: null,
        errorMessage: null,
      });
    }
  }

  private async getOrCacheRemoteAudio(
    cacheKey: string,
    remoteUrl: string,
    accentLabel: string
  ): Promise<{ blobUrl: string; fromCache: boolean } | null> {
    const existing = this.memoryCache.get(cacheKey);
    if (existing) {
      return { blobUrl: existing.blobUrl, fromCache: true };
    }

    try {
      const response = await this.fetchImpl(remoteUrl);
      if (!response.ok) return null;

      // Persist in browser Cache Storage when available for true offline replay
      if (typeof caches !== 'undefined' && typeof Response !== 'undefined') {
        try {
          const cache = await caches.open(CACHE_NAME);
          const cloned = response.clone();
          const headers = new Headers(cloned.headers);
          headers.set('X-Pronunciation-Accent', accentLabel);
          const stored = new Response(await cloned.arrayBuffer(), {
            status: 200,
            headers,
          });
          await cache.put(new Request(`https://local.cache/${encodeURIComponent(cacheKey)}`), stored);
        } catch {
          // Cache Storage may be unavailable in restricted contexts; fall back to memory cache
        }
      }

      const blob = await response.blob();
      const blobUrl =
        typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function'
          ? URL.createObjectURL(blob)
          : remoteUrl;

      this.memoryCache.set(cacheKey, { blobUrl, accentLabel });
      return { blobUrl, fromCache: false };
    } catch {
      return null;
    }
  }

  private async readFromBrowserCache(cacheKey: string): Promise<CachedMediaRecord | null> {
    if (typeof caches === 'undefined') return null;
    try {
      const cache = await caches.open(CACHE_NAME);
      const match = await cache.match(`https://local.cache/${encodeURIComponent(cacheKey)}`);
      if (!match) return null;

      const accentLabel = match.headers.get('X-Pronunciation-Accent') ?? 'Native';
      const blob = await match.blob();
      const blobUrl = URL.createObjectURL(blob);
      return { blobUrl, accentLabel };
    } catch {
      return null;
    }
  }

  private playHtmlAudio(url: string, rate: number, token: number): Promise<void> {
    return new Promise((resolve, reject) => {
      if (typeof Audio === 'undefined') {
        resolve();
        return;
      }

      const audio = new Audio(url);
      audio.playbackRate = rate;
      this.activeAudioElement = audio;

      let settled = false;
      const done = () => {
        if (!settled) {
          settled = true;
          if (this.activeAudioElement === audio) {
            this.activeAudioElement = null;
          }
          resolve();
        }
      };

      audio.onended = done;
      audio.onpause = () => {
        if (token !== this.playbackToken) done();
      };
      audio.onerror = () => {
        if (!settled) {
          settled = true;
          if (this.activeAudioElement === audio) {
            this.activeAudioElement = null;
          }
          reject(new Error('Audio element failed to decode stream'));
        }
      };

      audio.play().catch((err) => {
        if (!settled) {
          settled = true;
          if (this.activeAudioElement === audio) {
            this.activeAudioElement = null;
          }
          reject(err);
        }
      });
    });
  }

  private speakWithEnhancedFallback(
    text: string,
    rate: number,
    token: number
  ): Promise<void> {
    return new Promise((resolve) => {
      if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
        globalThis.setTimeout(resolve, 650);
        return;
      }

      const utterance = new SpeechSynthesisUtterance(text);
      utterance.lang = 'en-US';
      utterance.rate = rate;

      const voices = window.speechSynthesis.getVoices();
      const preferred = selectBestOfflineVoice(voices, 'en-US');
      if (preferred) {
        utterance.voice = preferred;
      }

      let settled = false;
      const startedAt = Date.now();
      const finish = () => {
        if (!settled) {
          settled = true;
          resolve();
        }
      };

      utterance.onend = finish;
      utterance.onerror = () => {
        const elapsed = Date.now() - startedAt;
        if (elapsed < 150) {
          globalThis.setTimeout(() => {
            if (token === this.playbackToken) finish();
          }, 1200);
        } else {
          finish();
        }
      };
      window.speechSynthesis.speak(utterance);

      // Safety timeout for headless environments where onend does not fire
      globalThis.setTimeout(() => {
        if (token === this.playbackToken) {
          finish();
        }
      }, Math.max(1400, Math.min(text.length * 80, 4200)));
    });
  }
}

export const audioPronunciationManager = new AudioPronunciationManager();
