export interface FreeDictionaryPhonetic {
  text?: string;
  audio?: string;
}

export interface FreeDictionaryEntryResponse {
  word?: string;
  phonetics?: FreeDictionaryPhonetic[];
}

export interface ResolvedHumanAudio {
  word: string;
  audioUrl: string;
  accent: 'US' | 'UK' | 'Native';
}

const SINGLE_WORD_REGEX = /^[a-zA-Z][a-zA-Z'-]{1,28}$/;

/**
 * Determines whether text can be looked up as a single English word on the Free Dictionary API.
 * For slash-separated headwords (e.g. "Brag / Show off" or "All good / Convenient"), extracts
 * the first clean single English word when `allowHeadwordSplit` is true.
 */
export function extractSingleWordCandidate(
  text: string,
  allowHeadwordSplit = false
): string | null {
  const trimmed = text.trim();
  if (!trimmed) return null;

  if (SINGLE_WORD_REGEX.test(trimmed)) {
    return trimmed.toLowerCase();
  }

  if (allowHeadwordSplit && trimmed.includes('/')) {
    const parts = trimmed.split('/').map((part) => part.trim());
    for (const part of parts) {
      if (SINGLE_WORD_REGEX.test(part)) {
        return part.toLowerCase();
      }
    }
  }

  return null;
}

/**
 * Normalizes audio URLs returned by Free Dictionary API (some start with "//").
 */
export function normalizeAudioUrl(rawUrl: string): string | null {
  const cleaned = rawUrl.trim();
  if (!cleaned) return null;
  if (cleaned.startsWith('//')) return `https:${cleaned}`;
  if (cleaned.startsWith('https://') || cleaned.startsWith('http://')) {
    return cleaned;
  }
  return null;
}

/**
 * Parses a Free Dictionary API payload and selects the highest-priority human MP3 recording:
 * 1. US native pronunciation (-us.mp3 / /us/)
 * 2. UK native pronunciation (-uk.mp3 / /uk/)
 * 3. Any other valid native MP3 recording
 */
export function selectPreferredAudioUrl(
  entries: FreeDictionaryEntryResponse[],
  word: string
): ResolvedHumanAudio | null {
  if (!Array.isArray(entries) || entries.length === 0) return null;

  const candidates: Array<{ url: string; accent: 'US' | 'UK' | 'Native'; priority: number }> = [];

  for (const entry of entries) {
    if (!Array.isArray(entry.phonetics)) continue;
    for (const phonetic of entry.phonetics) {
      if (!phonetic?.audio) continue;
      const normalized = normalizeAudioUrl(phonetic.audio);
      if (!normalized) continue;

      const lower = normalized.toLowerCase();
      if (lower.includes('-us.') || lower.includes('_us.') || lower.includes('/us/')) {
        candidates.push({ url: normalized, accent: 'US', priority: 3 });
      } else if (lower.includes('-uk.') || lower.includes('_uk.') || lower.includes('/uk/')) {
        candidates.push({ url: normalized, accent: 'UK', priority: 2 });
      } else {
        candidates.push({ url: normalized, accent: 'Native', priority: 1 });
      }
    }
  }

  if (candidates.length === 0) return null;
  candidates.sort((a, b) => b.priority - a.priority);

  return {
    word,
    audioUrl: candidates[0].url,
    accent: candidates[0].accent,
  };
}

/**
 * Fetches human-recorded MP3 metadata from the Free Dictionary API.
 */
export async function fetchFreeDictionaryAudio(
  word: string,
  fetchImpl: typeof fetch = fetch,
  timeoutMs = 5000
): Promise<ResolvedHumanAudio | null> {
  const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
  const timer = controller
    ? globalThis.setTimeout(() => controller.abort(), timeoutMs)
    : null;

  try {
    const endpoint = `https://api.dictionaryapi.dev/api/v2/entries/en/${encodeURIComponent(word.toLowerCase())}`;
    const response = await fetchImpl(endpoint, {
      method: 'GET',
      signal: controller?.signal,
    });
    if (!response.ok) return null;

    const payload = (await response.json()) as FreeDictionaryEntryResponse[];
    return selectPreferredAudioUrl(payload, word.toLowerCase());
  } catch {
    return null;
  } finally {
    if (timer !== null) {
      globalThis.clearTimeout(timer);
    }
  }
}
