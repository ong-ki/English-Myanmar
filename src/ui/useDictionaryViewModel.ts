import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AudioPlaybackState,
  audioPronunciationManager,
} from '../audio/audioPronunciationManager';
import { dictionaryRepository } from '../data/dictionaryRepository';
import { DictionaryEntry, PartOfSpeechFilter } from '../domain/models';
import {
  addRecentSearch,
  filterAndRankEntries,
  findSimilarEntries,
  getLiveSuggestions,
  pickDifferentEntryId,
} from '../domain/searchEngine';

export type ActiveTab = 'dictionary' | 'saved' | 'android';

export function useDictionaryViewModel() {
  const allEntries = useMemo(() => dictionaryRepository.getAllEntries(), []);
  const partsOfSpeech = useMemo(() => dictionaryRepository.getAvailablePartsOfSpeech(), []);

  const [activeTab, setActiveTab] = useState<ActiveTab>('dictionary');
  const [query, setQuery] = useState('');
  const [partOfSpeech, setPartOfSpeech] = useState<PartOfSpeechFilter>('All');
  const [selectedEntryId, setSelectedEntryId] = useState<number>(allEntries[0]?.id ?? 1);
  const [mobileDetailOpen, setMobileDetailOpen] = useState(false);
  const [savedIds, setSavedIds] = useState<number[]>(() => dictionaryRepository.loadSavedIds());
  const [recentSearches, setRecentSearches] = useState<string[]>(() =>
    dictionaryRepository.loadRecentSearches()
  );
  const [speechRate, setSpeechRate] = useState<1.0 | 0.75>(1.0);
  const [isOffline, setIsOffline] = useState<boolean>(() =>
    typeof navigator !== 'undefined' ? navigator.onLine === false : false
  );
  const [audioState, setAudioState] = useState<AudioPlaybackState>(() =>
    audioPronunciationManager.getState()
  );

  const savedIdSet = useMemo(() => new Set(savedIds), [savedIds]);

  const filteredEntries = useMemo(
    () =>
      filterAndRankEntries(allEntries, {
        query,
        partOfSpeech,
      }),
    [allEntries, query, partOfSpeech]
  );

  const allMatchesIgnoringPosCount = useMemo(() => {
    if (partOfSpeech === 'All' || !query.trim()) return 0;
    return filterAndRankEntries(allEntries, {
      query,
      partOfSpeech: 'All',
    }).length;
  }, [allEntries, query, partOfSpeech]);

  const similarMatch = useMemo(() => {
    if (filteredEntries.length > 0 || !query.trim()) {
      return { entries: [] as DictionaryEntry[], isFuzzyMatch: false };
    }
    return findSimilarEntries(allEntries, query, 4);
  }, [allEntries, filteredEntries.length, query]);

  const liveSuggestions = useMemo(
    () => getLiveSuggestions(allEntries, query, 5),
    [allEntries, query]
  );

  const savedEntries = useMemo(
    () => allEntries.filter((entry) => savedIdSet.has(entry.id)),
    [allEntries, savedIdSet]
  );

  const selectedEntry: DictionaryEntry | null = useMemo(() => {
    const direct = allEntries.find((entry) => entry.id === selectedEntryId);
    if (direct) return direct;
    return filteredEntries[0] ?? allEntries[0] ?? null;
  }, [allEntries, filteredEntries, selectedEntryId]);

  useEffect(() => {
    if (filteredEntries.length > 0 && !filteredEntries.some((item) => item.id === selectedEntryId)) {
      setSelectedEntryId(filteredEntries[0].id);
    }
  }, [filteredEntries, selectedEntryId]);

  useEffect(() => {
    const unsubscribe = audioPronunciationManager.subscribe(setAudioState);
    return () => {
      unsubscribe();
      audioPronunciationManager.stop();
    };
  }, []);

  useEffect(() => {
    if (typeof window === 'undefined') return;
    const handleOnline = () => setIsOffline(false);
    const handleOffline = () => setIsOffline(true);
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
    };
  }, []);

  const recordRecentSearch = useCallback((term: string) => {
    setRecentSearches((prev) => {
      const next = addRecentSearch(prev, term, 6);
      dictionaryRepository.persistRecentSearches(next);
      return next;
    });
  }, []);

  const selectEntry = useCallback((id: number, openMobileDetail = true) => {
    setSelectedEntryId(id);
    if (openMobileDetail) {
      setMobileDetailOpen(true);
    }
  }, []);

  const selectSuggestion = useCallback(
    (entry: DictionaryEntry) => {
      recordRecentSearch(entry.burmeseWord);
      setQuery('');
      setPartOfSpeech('All');
      setSelectedEntryId(entry.id);
      setMobileDetailOpen(true);
    },
    [recordRecentSearch]
  );

  const submitSearch = useCallback(
    (term?: string) => {
      const target = (term ?? query).trim();
      if (!target) return;
      recordRecentSearch(target);
      const topMatch = getLiveSuggestions(allEntries, target, 1)[0];
      if (topMatch) {
        setSelectedEntryId(topMatch.id);
        setMobileDetailOpen(true);
      }
    },
    [allEntries, query, recordRecentSearch]
  );

  const applyRecentSearch = useCallback(
    (term: string) => {
      setQuery(term);
      setPartOfSpeech('All');
      recordRecentSearch(term);
      const topMatch = getLiveSuggestions(allEntries, term, 1)[0];
      if (topMatch) {
        setSelectedEntryId(topMatch.id);
      }
    },
    [allEntries, recordRecentSearch]
  );

  const removeRecentSearch = useCallback((term: string) => {
    setRecentSearches((prev) => {
      const next = prev.filter((item) => item !== term);
      dictionaryRepository.persistRecentSearches(next);
      return next;
    });
  }, []);

  const clearRecentSearches = useCallback(() => {
    setRecentSearches([]);
    dictionaryRepository.persistRecentSearches([]);
  }, []);

  const openSavedEntry = useCallback((id: number) => {
    setQuery('');
    setPartOfSpeech('All');
    setSelectedEntryId(id);
    setActiveTab('dictionary');
    setMobileDetailOpen(true);
  }, []);

  const toggleSave = useCallback((id: number) => {
    setSavedIds((prev) => {
      const next = prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id];
      dictionaryRepository.persistSavedIds(next);
      return next;
    });
  }, []);

  const toggleSpeechRate = useCallback(() => {
    setSpeechRate((prev) => (prev === 1.0 ? 0.75 : 1.0));
  }, []);

  const speak = useCallback(
    (
      key: string,
      text: string,
      kind: 'word' | 'slang' | 'sentence' = 'word',
      audioUrl?: string | null
    ) => {
      void audioPronunciationManager.play({
        key,
        text,
        kind,
        audioUrl,
        rate: speechRate,
      });
    },
    [speechRate]
  );

  const dismissAudioError = useCallback(() => {
    audioPronunciationManager.clearError();
  }, []);

  const pickRandomEntry = useCallback(() => {
    const pool = filteredEntries.length > 1 ? filteredEntries : allEntries;
    const nextId = pickDifferentEntryId(pool, selectedEntryId);
    if (nextId !== null) {
      setActiveTab('dictionary');
      setSelectedEntryId(nextId);
      setMobileDetailOpen(true);
    }
  }, [allEntries, filteredEntries, selectedEntryId]);

  const navigateStep = useCallback(
    (delta: -1 | 1) => {
      const pool = filteredEntries.length > 0 ? filteredEntries : allEntries;
      if (pool.length === 0) return;
      const currentIdx = pool.findIndex((item) => item.id === selectedEntryId);
      const nextIdx =
        currentIdx === -1 ? 0 : (currentIdx + delta + pool.length) % pool.length;
      setSelectedEntryId(pool[nextIdx].id);
    },
    [allEntries, filteredEntries, selectedEntryId]
  );

  const clearFilters = useCallback(() => {
    setQuery('');
    setPartOfSpeech('All');
  }, []);

  return {
    allEntries,
    filteredEntries,
    allMatchesIgnoringPosCount,
    similarMatch,
    liveSuggestions,
    savedEntries,
    recentSearches,
    partsOfSpeech,
    activeTab,
    setActiveTab,
    query,
    setQuery,
    partOfSpeech,
    setPartOfSpeech,
    selectedEntry,
    selectedEntryId,
    selectEntry,
    selectSuggestion,
    submitSearch,
    applyRecentSearch,
    removeRecentSearch,
    clearRecentSearches,
    openSavedEntry,
    mobileDetailOpen,
    setMobileDetailOpen,
    savedIds,
    savedIdSet,
    toggleSave,
    speechRate,
    toggleSpeechRate,
    isOffline,
    audioState,
    speak,
    dismissAudioError,
    pickRandomEntry,
    navigateStep,
    clearFilters,
  };
}
