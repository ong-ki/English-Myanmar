import { DictionaryEntry, PartOfSpeechFilter } from '../domain/models';
import seedData from './dictionarySeed.json';

const BOOKMARKS_STORAGE_KEY = 'mm_eng_slang_bookmarks_v1';
const RECENT_SEARCHES_STORAGE_KEY = 'mm_eng_slang_recent_searches_v1';

export class DictionaryRepository {
  private readonly entries: DictionaryEntry[];

  constructor(initialEntries: DictionaryEntry[] = seedData as DictionaryEntry[]) {
    this.entries = initialEntries;
  }

  getAllEntries(): DictionaryEntry[] {
    return this.entries;
  }

  getEntryById(id: number): DictionaryEntry | undefined {
    return this.entries.find((entry) => entry.id === id);
  }

  getAvailablePartsOfSpeech(): PartOfSpeechFilter[] {
    const unique = new Set<DictionaryEntry['partOfSpeech']>();
    for (const entry of this.entries) {
      unique.add(entry.partOfSpeech);
    }
    return ['All', ...Array.from(unique)];
  }

  loadSavedIds(): number[] {
    if (typeof window === 'undefined') return [];
    try {
      const raw = window.localStorage.getItem(BOOKMARKS_STORAGE_KEY);
      if (!raw) return [];
      const parsed = JSON.parse(raw);
      if (!Array.isArray(parsed)) return [];
      return parsed.filter((id): id is number => typeof id === 'number');
    } catch {
      return [];
    }
  }

  persistSavedIds(ids: number[]): void {
    if (typeof window === 'undefined') return;
    try {
      window.localStorage.setItem(BOOKMARKS_STORAGE_KEY, JSON.stringify(ids));
    } catch {
      // Ignore storage quota errors gracefully
    }
  }

  loadRecentSearches(): string[] {
    if (typeof window === 'undefined') return [];
    try {
      const raw = window.localStorage.getItem(RECENT_SEARCHES_STORAGE_KEY);
      if (!raw) return [];
      const parsed = JSON.parse(raw);
      if (!Array.isArray(parsed)) return [];
      return parsed.filter((item): item is string => typeof item === 'string' && item.trim().length > 0);
    } catch {
      return [];
    }
  }

  persistRecentSearches(terms: string[]): void {
    if (typeof window === 'undefined') return;
    try {
      window.localStorage.setItem(RECENT_SEARCHES_STORAGE_KEY, JSON.stringify(terms));
    } catch {
      // Ignore storage quota errors gracefully
    }
  }
}

export const dictionaryRepository = new DictionaryRepository();
