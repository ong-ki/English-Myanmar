export interface VoiceSynthesisRequest {
  text: string;
  rate: number;
  lang?: string;
}

export interface VoiceSynthesisResult {
  audioBlob?: Blob;
  audioUrl?: string;
  providerName: string;
}

/**
 * Pluggable interface for Neural TTS providers (e.g., ElevenLabs or Google Cloud Neural2 TTS).
 * Implement this interface and pass it into AudioPronunciationManager to synthesize
 * practical sentences and multi-word slang phrases with natural neural voices.
 */
export interface VoiceProvider {
  readonly id: string;
  readonly displayName: string;
  isConfigured(): boolean;
  synthesize(request: VoiceSynthesisRequest): Promise<VoiceSynthesisResult | null>;
}

/**
 * ElevenLabs Neural Voice provider implementation.
 * Reads optional VITE_NEURAL_TTS_API_KEY / server proxy endpoint when configured.
 */
export class ElevenLabsVoiceProvider implements VoiceProvider {
  readonly id = 'elevenlabs';
  readonly displayName = 'ElevenLabs Neural';

  constructor(
    private readonly apiKey: string | null = null,
    private readonly voiceId = '21m00Tcm4TlvDq8ikWAM',
    private readonly fetchImpl: typeof fetch = fetch
  ) {}

  isConfigured(): boolean {
    return Boolean(this.apiKey && this.apiKey.trim().length > 0);
  }

  async synthesize(request: VoiceSynthesisRequest): Promise<VoiceSynthesisResult | null> {
    if (!this.isConfigured() || !this.apiKey) return null;

    const response = await this.fetchImpl(
      `https://api.elevenlabs.io/v1/text-to-speech/${encodeURIComponent(this.voiceId)}`,
      {
        method: 'POST',
        headers: {
          'xi-api-key': this.apiKey,
          'Content-Type': 'application/json',
          Accept: 'audio/mpeg',
        },
        body: JSON.stringify({
          text: request.text,
          model_id: 'eleven_turbo_v2_5',
        }),
      }
    );

    if (!response.ok) return null;
    const blob = await response.blob();
    return {
      audioBlob: blob,
      providerName: this.displayName,
    };
  }
}

/**
 * Selects the highest-quality natural/enhanced English voice available on the device
 * strictly as a lightweight offline fallback when no cached MP3 or Neural TTS is available.
 */
export function selectBestOfflineVoice(
  voices: SpeechSynthesisVoice[],
  preferredLang = 'en-US'
): SpeechSynthesisVoice | null {
  if (!voices.length) return null;

  const englishVoices = voices.filter((v) =>
    v.lang.toLowerCase().startsWith('en')
  );
  if (!englishVoices.length) return null;

  const scoreVoice = (voice: SpeechSynthesisVoice): number => {
    const name = voice.name.toLowerCase();
    const lang = voice.lang.toLowerCase();
    let score = 0;

    if (name.includes('natural') || name.includes('neural') || name.includes('enhanced') || name.includes('premium')) {
      score += 50;
    }
    if (name.includes('google us english') || name.includes('samantha') || name.includes('daniel') || name.includes('aria')) {
      score += 35;
    }
    if (!voice.localService) {
      score += 15;
    }
    if (lang === preferredLang.toLowerCase()) {
      score += 20;
    } else if (lang === 'en-gb') {
      score += 15;
    }

    return score;
  };

  return [...englishVoices].sort((a, b) => scoreVoice(b) - scoreVoice(a))[0] ?? null;
}
