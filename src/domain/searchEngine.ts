import { DictionaryEntry, PartOfSpeechFilter } from './models';

export interface SearchOptions {
  query: string;
  partOfSpeech: PartOfSpeechFilter;
  savedOnly?: boolean;
  savedIds?: Set<number>;
}

/**
 * Normalizes Burmese and English strings for fast, forgiving indexed lookup.
 */
export function normalizeQuery(input: string): string {
  return input.normalize('NFC').trim().toLowerCase();
}

/**
 * Computes relevance score for a dictionary entry against a normalized query.
 * Higher scores sort first: exact Burmese match > Burmese prefix > English/slang prefix > substring match.
 */
export function scoreEntryMatch(entry: DictionaryEntry, normalizedQuery: string): number {
  if (!normalizedQuery) return 1;

  const burmese = entry.burmeseWord.normalize('NFC').toLowerCase();
  const roman = entry.romanization.toLowerCase();
  const english = entry.englishWord.toLowerCase();
  const meaning = entry.meaning.toLowerCase();

  if (burmese === normalizedQuery) return 100;
  if (burmese.startsWith(normalizedQuery)) return 90;
  if (english === normalizedQuery || roman === normalizedQuery) return 85;
  if (english.startsWith(normalizedQuery) || roman.startsWith(normalizedQuery)) return 75;

  for (const slang of entry.localSlang) {
    const term = slang.term.toLowerCase();
    if (term === normalizedQuery) return 82;
    if (term.startsWith(normalizedQuery)) return 72;
    if (term.includes(normalizedQuery)) return 60;
    if (slang.context.toLowerCase().includes(normalizedQuery) || slang.burmeseNote.toLowerCase().includes(normalizedQuery)) {
      return 45;
    }
  }

  if (burmese.includes(normalizedQuery)) return 65;
  if (english.includes(normalizedQuery) || roman.includes(normalizedQuery)) return 55;
  if (meaning.includes(normalizedQuery)) return 40;

  for (const sentence of entry.exampleSentences) {
    if (
      sentence.english.toLowerCase().includes(normalizedQuery) ||
      sentence.burmese.normalize('NFC').toLowerCase().includes(normalizedQuery)
    ) {
      return 30;
    }
  }

  return 0;
}

/**
 * Filters and ranks dictionary entries by search query, part of speech, and optional saved filter.
 */
export function filterAndRankEntries(
  entries: DictionaryEntry[],
  options: SearchOptions
): DictionaryEntry[] {
  const normalized = normalizeQuery(options.query);

  const scored: Array<{ entry: DictionaryEntry; score: number }> = [];

  for (const entry of entries) {
    if (options.partOfSpeech !== 'All' && entry.partOfSpeech !== options.partOfSpeech) {
      continue;
    }
    if (options.savedOnly && options.savedIds && !options.savedIds.has(entry.id)) {
      continue;
    }

    const score = scoreEntryMatch(entry, normalized);
    if (score > 0) {
      scored.push({ entry, score });
    }
  }

  if (!normalized) {
    return scored.map((item) => item.entry);
  }

  return scored
    .sort((a, b) => b.score - a.score || a.entry.id - b.entry.id)
    .map((item) => item.entry);
}

/**
 * Picks a deterministic or random next entry ID different from the current selection.
 */
export function pickDifferentEntryId(
  entries: DictionaryEntry[],
  currentId: number | null,
  randomFn: () => number = Math.random
): number | null {
  if (entries.length === 0) return null;
  if (entries.length === 1) return entries[0].id;

  const candidates = entries.filter((item) => item.id !== currentId);
  const index = Math.floor(randomFn() * candidates.length);
  return candidates[Math.min(index, candidates.length - 1)].id;
}

/**
 * Returns top live suggestions as the user types a Burmese or English query.
 */
export function getLiveSuggestions(
  entries: DictionaryEntry[],
  query: string,
  limit = 5
): DictionaryEntry[] {
  const normalized = normalizeQuery(query);
  if (!normalized) return [];

  return filterAndRankEntries(entries, {
    query: normalized,
    partOfSpeech: 'All',
  }).slice(0, limit);
}

/**
 * Prepends a search term to recent searches, deduplicating case-insensitively and capping length.
 */
export function addRecentSearch(
  existing: string[],
  term: string,
  maxItems = 6
): string[] {
  const cleaned = term.normalize('NFC').trim();
  if (!cleaned) return existing;

  const lower = cleaned.toLowerCase();
  const deduped = existing.filter((item) => item.normalize('NFC').toLowerCase() !== lower);
  return [cleaned, ...deduped].slice(0, maxItems);
}

/**
 * Computes Levenshtein edit distance between two normalized strings.
 */
export function levenshteinDistance(a: string, b: string): number {
  if (a === b) return 0;
  if (a.length === 0) return b.length;
  if (b.length === 0) return a.length;

  let prev = new Array<number>(b.length + 1);
  let curr = new Array<number>(b.length + 1);

  for (let j = 0; j <= b.length; j += 1) {
    prev[j] = j;
  }

  for (let i = 1; i <= a.length; i += 1) {
    curr[0] = i;
    for (let j = 1; j <= b.length; j += 1) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      curr[j] = Math.min(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost);
    }
    const swap = prev;
    prev = curr;
    curr = swap;
  }

  return prev[b.length];
}

function bigramSimilarity(a: string, b: string): number {
  if (a.length < 2 || b.length < 2) return 0;
  const counts = new Map<string, number>();
  for (let i = 0; i < a.length - 1; i += 1) {
    const bg = a.slice(i, i + 2);
    counts.set(bg, (counts.get(bg) ?? 0) + 1);
  }
  let matches = 0;
  for (let i = 0; i < b.length - 1; i += 1) {
    const bg = b.slice(i, i + 2);
    const remaining = counts.get(bg) ?? 0;
    if (remaining > 0) {
      matches += 1;
      counts.set(bg, remaining - 1);
    }
  }
  return (2 * matches) / (a.length - 1 + (b.length - 1));
}

function stringSimilarity(query: string, candidate: string): number {
  if (!query || !candidate) return 0;
  if (candidate === query) return 1;
  if (candidate.includes(query) || query.includes(candidate)) {
    return 0.78 + 0.15 * (Math.min(query.length, candidate.length) / Math.max(query.length, candidate.length));
  }

  const maxLen = Math.max(query.length, candidate.length);
  const editSim = 1 - levenshteinDistance(query, candidate) / maxLen;
  const diceSim = bigramSimilarity(query, candidate);
  return Math.max(editSim, diceSim * 0.95);
}

export interface SimilarEntryResult {
  entries: DictionaryEntry[];
  isFuzzyMatch: boolean;
}

/**
 * Finds closest similar dictionary entries when an exact search returns no matches.
 * Uses edit distance & character bigrams across Burmese headwords, romanization, English meanings, and slang.
 * Falls back to popular everyday entries if the query has no close lexical match.
 */
export function findSimilarEntries(
  entries: DictionaryEntry[],
  query: string,
  limit = 4
): SimilarEntryResult {
  const normalized = normalizeQuery(query);
  if (!normalized || entries.length === 0) {
    return { entries: entries.slice(0, limit), isFuzzyMatch: false };
  }

  const scored = entries.map((entry) => {
    const candidates: string[] = [
      entry.burmeseWord.normalize('NFC').toLowerCase(),
      entry.romanization.toLowerCase(),
      ...entry.englishWord
        .toLowerCase()
        .split(/[\/,]+/)
        .map((part) => part.trim()),
      ...entry.localSlang.map((s) => s.term.toLowerCase()),
    ].filter(Boolean);

    let best = 0;
    for (const candidate of candidates) {
      const score = stringSimilarity(normalized, candidate);
      if (score > best) best = score;
      for (const word of candidate.split(/\s+/)) {
        if (word.length >= 2) {
          const wordScore = stringSimilarity(normalized, word);
          if (wordScore > best) best = wordScore;
        }
      }
    }

    return { entry, score: best };
  });

  const closeMatches = scored
    .filter((item) => item.score >= 0.42)
    .sort((a, b) => b.score - a.score || a.entry.id - b.entry.id)
    .slice(0, limit)
    .map((item) => item.entry);

  if (closeMatches.length > 0) {
    return { entries: closeMatches, isFuzzyMatch: true };
  }

  return {
    entries: entries.slice(0, limit),
    isFuzzyMatch: false,
  };
}


