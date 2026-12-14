import { FormEvent, useEffect, useRef } from 'react';
import { ArrowUpRight, Bookmark, ChevronRight, History, Search, Sparkles, WifiOff, X } from 'lucide-react';
import { DictionaryEntry, PartOfSpeechFilter } from '../domain/models';
import { SimilarEntryResult } from '../domain/searchEngine';

const STARTER_SEARCH_TERMS = ['မိုက်တယ်', 'အဆင်ပြေတယ်', 'flex', 'chill'];

interface WordListPanelProps {
  entries: DictionaryEntry[];
  liveSuggestions: DictionaryEntry[];
  similarMatch: SimilarEntryResult;
  allMatchesIgnoringPosCount: number;
  savedEntries: DictionaryEntry[];
  recentSearches: string[];
  totalCount: number;
  selectedEntryId: number | null;
  savedIdSet: Set<number>;
  query: string;
  partOfSpeech: PartOfSpeechFilter;
  partsOfSpeech: PartOfSpeechFilter[];
  isOffline: boolean;
  onQueryChange: (value: string) => void;
  onSubmitSearch: () => void;
  onSelectSuggestion: (entry: DictionaryEntry) => void;
  onApplyRecentSearch: (term: string) => void;
  onClearRecentSearches: () => void;
  onPartOfSpeechChange: (value: PartOfSpeechFilter) => void;
  onSelectEntry: (id: number) => void;
  onClearFilters: () => void;
}

export function WordListPanel({
  entries,
  liveSuggestions,
  similarMatch,
  allMatchesIgnoringPosCount,
  savedEntries,
  recentSearches,
  totalCount,
  selectedEntryId,
  savedIdSet,
  query,
  partOfSpeech,
  partsOfSpeech,
  isOffline,
  onQueryChange,
  onSubmitSearch,
  onSelectSuggestion,
  onApplyRecentSearch,
  onClearRecentSearches,
  onPartOfSpeechChange,
  onSelectEntry,
  onClearFilters,
}: WordListPanelProps) {
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (
        event.key === '/' &&
        document.activeElement?.tagName !== 'INPUT' &&
        document.activeElement?.tagName !== 'TEXTAREA'
      ) {
        event.preventDefault();
        inputRef.current?.focus();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, []);

  const handleFormSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    onSubmitSearch();
  };

  const hasQuery = query.trim().length > 0;

  return (
    <aside
      aria-label="Home and search panel"
      className="flex flex-col bg-white border border-slate-200/80 rounded-2xl overflow-hidden lg:h-[calc(100vh-112px)] lg:sticky lg:top-20"
    >
      <div className="p-4 border-b border-slate-100 space-y-3 bg-white">
        {isOffline && (
          <div
            role="status"
            aria-live="polite"
            className="flex items-center gap-2 px-3 py-2 rounded-xl bg-amber-50 border border-amber-200/80 text-xs font-medium text-amber-900"
          >
            <WifiOff className="w-3.5 h-3.5 text-amber-700 shrink-0" aria-hidden="true" />
            <span>Offline mode — local dictionary, bookmarks &amp; cached audio work offline.</span>
          </div>
        )}

        {/* Instant Burmese Unicode Search Bar */}
        <form onSubmit={handleFormSubmit} role="search" className="relative">
          <label htmlFor="dictionary-search" className="sr-only">
            Search Burmese words, English meanings, or slang
          </label>
          <Search
            className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none"
            aria-hidden="true"
          />
          <input
            ref={inputRef}
            id="dictionary-search"
            type="search"
            value={query}
            onChange={(e) => onQueryChange(e.target.value)}
            placeholder="Search Burmese, English, or slang"
            autoComplete="off"
            className={`w-full min-h-[44px] pl-10 ${
              query ? 'pr-10' : 'pr-4'
            } py-2.5 text-sm text-slate-900 placeholder:text-slate-400 bg-slate-50 border border-slate-200/90 rounded-xl focus:bg-white focus:outline-none focus:border-teal-700 focus:ring-2 focus:ring-teal-700/15 transition-all burmese-text [&::-webkit-search-cancel-button]:appearance-none [&::-webkit-search-decoration]:appearance-none`}
          />
          {query && (
            <button
              type="button"
              onClick={() => onQueryChange('')}
              aria-label="Clear search query"
              className="absolute right-1.5 top-1/2 -translate-y-1/2 w-8 h-8 flex items-center justify-center text-slate-400 hover:text-slate-700 rounded-lg transition-colors"
            >
              <X className="w-4 h-4" aria-hidden="true" />
            </button>
          )}
        </form>

        {/* Live Search Suggestions Tray */}
        {hasQuery && liveSuggestions.length > 0 && (
          <div
            aria-label="Live search suggestions"
            className="bg-slate-50/90 border border-slate-200/80 rounded-xl overflow-hidden"
          >
            <div className="px-3 py-1.5 text-[11px] font-semibold text-slate-500 border-b border-slate-200/70 flex items-center justify-between">
              <span>Live Suggestions</span>
              <span className="tabular-nums">{liveSuggestions.length} matches</span>
            </div>
            <div className="divide-y divide-slate-200/60">
              {liveSuggestions.map((item) => (
                <button
                  key={`suggestion-${item.id}`}
                  type="button"
                  onClick={() => onSelectSuggestion(item)}
                  aria-label={`Open suggestion ${item.burmeseWord} (${item.englishWord})`}
                  className="w-full text-left px-3 py-2.5 min-h-[48px] flex items-center justify-between gap-3 bg-white hover:bg-teal-50/70 transition-colors"
                >
                  <div className="min-w-0 flex-1">
                    <p className="text-sm font-semibold text-slate-900 burmese-text truncate">
                      {item.burmeseWord}
                    </p>
                    <p className="text-xs text-slate-500 truncate">{item.englishWord}</p>
                  </div>
                  <div className="flex items-center gap-1 text-xs font-medium text-teal-800 shrink-0">
                    <span>{item.localSlang[0]?.term}</span>
                    <ArrowUpRight className="w-3.5 h-3.5 text-teal-700" aria-hidden="true" />
                  </div>
                </button>
              ))}
            </div>
          </div>
        )}

        {/* Recent Searches or Starter Prompts (empty search state) */}
        {!hasQuery && recentSearches.length > 0 ? (
          <section aria-labelledby="recent-searches-heading" className="pt-0.5 space-y-2">
            <div className="flex items-center justify-between">
              <h2
                id="recent-searches-heading"
                className="text-xs font-semibold text-slate-600"
              >
                Recent Searches
              </h2>
              <button
                type="button"
                onClick={onClearRecentSearches}
                className="text-xs font-medium text-teal-700 hover:text-teal-900 transition-colors"
              >
                Clear
              </button>
            </div>
            <div className="flex flex-wrap gap-1.5">
              {recentSearches.map((term) => (
                <button
                  key={term}
                  type="button"
                  onClick={() => onApplyRecentSearch(term)}
                  className="inline-flex items-center gap-1.5 min-h-[34px] px-2.5 py-1 text-xs font-medium text-slate-700 bg-slate-100 hover:bg-teal-50 hover:text-teal-900 rounded-lg transition-colors burmese-text"
                >
                  <History className="w-3.5 h-3.5 text-slate-400 shrink-0" aria-hidden="true" />
                  <span>{term}</span>
                </button>
              ))}
            </div>
          </section>
        ) : !hasQuery ? (
          <section aria-labelledby="starter-searches-heading" className="pt-0.5 space-y-2">
            <h2
              id="starter-searches-heading"
              className="text-xs font-semibold text-slate-600"
            >
              Try Searching
            </h2>
            <div className="flex flex-wrap gap-1.5">
              {STARTER_SEARCH_TERMS.map((term) => (
                <button
                  key={term}
                  type="button"
                  onClick={() => onApplyRecentSearch(term)}
                  className="inline-flex items-center gap-1.5 min-h-[34px] px-2.5 py-1 text-xs font-medium text-teal-900 bg-teal-50/70 hover:bg-teal-100/80 rounded-lg transition-colors burmese-text"
                >
                  <Sparkles className="w-3 h-3 text-teal-700 shrink-0" aria-hidden="true" />
                  <span>{term}</span>
                </button>
              ))}
            </div>
          </section>
        ) : null}

        {/* Bookmarks / Favorites Quick Section (visible when idle) */}
        {!hasQuery && (
          <section aria-labelledby="home-bookmarks-heading" className="pt-0.5 space-y-2">
            <div className="flex items-center justify-between">
              <h2
                id="home-bookmarks-heading"
                className="text-xs font-semibold text-slate-600 tabular-nums"
              >
                Bookmarks ({savedEntries.length})
              </h2>
            </div>
            {savedEntries.length === 0 ? (
              <p className="text-xs text-slate-400">
                Save favorite words while reading to pin them here.
              </p>
            ) : (
              <div className="flex items-center gap-2 overflow-x-auto pb-1">
                {savedEntries.map((fav) => (
                  <button
                    key={`fav-home-${fav.id}`}
                    type="button"
                    onClick={() => onSelectEntry(fav.id)}
                    aria-label={`Open bookmarked word ${fav.burmeseWord}`}
                    className={`inline-flex items-center gap-1.5 min-h-[36px] px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap shrink-0 burmese-text ${
                      fav.id === selectedEntryId
                        ? 'border-amber-300 bg-amber-50 text-amber-950'
                        : 'border-slate-200 bg-white text-slate-800 hover:border-amber-300 hover:bg-amber-50/50'
                    }`}
                  >
                    <Bookmark
                      className="w-3.5 h-3.5 text-amber-600 fill-amber-600 shrink-0"
                      aria-hidden="true"
                    />
                    <span>{fav.burmeseWord}</span>
                  </button>
                ))}
              </div>
            )}
          </section>
        )}

        {/* Part-of-Speech Filter Bar */}
        <div
          role="group"
          aria-label="Filter by part of speech"
          className="flex items-center justify-between gap-0.5 sm:gap-1 p-1 bg-slate-100/90 rounded-xl"
        >
          {partsOfSpeech.map((pos) => {
            const active = partOfSpeech === pos;
            return (
              <button
                key={pos}
                type="button"
                onClick={() => onPartOfSpeechChange(pos)}
                aria-pressed={active}
                className={`px-2 sm:px-2.5 py-1.5 min-h-[36px] text-xs font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 ${
                  active
                    ? 'bg-white text-slate-950 shadow-xs'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {pos}
              </button>
            );
          })}
        </div>

        <div className="flex items-center justify-between text-xs text-slate-500 px-0.5 tabular-nums">
          <span>
            Showing {entries.length} of {totalCount} entries
          </span>
          {(query || partOfSpeech !== 'All') && (
            <button
              type="button"
              onClick={onClearFilters}
              className="text-teal-700 hover:text-teal-900 font-medium transition-colors"
            >
              Reset
            </button>
          )}
        </div>
      </div>

      {entries.length === 0 ? (
        <div
          className="flex-1 overflow-y-auto px-4 py-6 space-y-5"
          data-testid="no-match-state"
        >
          <div className="text-center space-y-1.5 px-2">
            <p className="font-display text-base font-semibold text-slate-900">
              No exact match for &ldquo;{query.trim() || partOfSpeech}&rdquo;
            </p>
            <p className="text-xs text-slate-500 leading-relaxed">
              {allMatchesIgnoringPosCount > 0
                ? `${allMatchesIgnoringPosCount} ${allMatchesIgnoringPosCount === 1 ? 'match exists' : 'matches exist'} outside the ${partOfSpeech} filter.`
                : 'Check the spelling or pick one of the closest words below.'}
            </p>
          </div>

          <div className="flex flex-wrap items-center justify-center gap-2">
            {allMatchesIgnoringPosCount > 0 && (
              <button
                type="button"
                onClick={() => onPartOfSpeechChange('All')}
                className="min-h-[40px] px-4 py-2 text-xs font-semibold text-white bg-teal-700 hover:bg-teal-800 rounded-xl transition-colors"
              >
                Show {allMatchesIgnoringPosCount} in All
              </button>
            )}
            <button
              type="button"
              onClick={onClearFilters}
              className="min-h-[40px] px-4 py-2 text-xs font-medium text-teal-800 bg-teal-50 hover:bg-teal-100 rounded-xl transition-colors"
            >
              Clear search &amp; filters
            </button>
          </div>

          {similarMatch.entries.length > 0 && (
            <section aria-labelledby="similar-words-heading" className="space-y-2.5 pt-2 border-t border-slate-100">
              <h3
                id="similar-words-heading"
                className="text-xs font-semibold text-slate-600 px-1"
              >
                {similarMatch.isFuzzyMatch ? 'Did you mean…' : 'Popular words to explore'}
              </h3>
              <div className="space-y-2">
                {similarMatch.entries.map((suggestion) => (
                  <button
                    key={`similar-${suggestion.id}`}
                    type="button"
                    onClick={() => onSelectSuggestion(suggestion)}
                    aria-label={`Open similar word ${suggestion.burmeseWord} (${suggestion.englishWord})`}
                    className="w-full text-left px-3.5 py-2.5 rounded-xl border border-slate-200/80 bg-slate-50/60 hover:bg-teal-50/70 hover:border-teal-200 transition-colors flex items-center justify-between gap-3"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-semibold text-slate-900 burmese-text truncate">
                        {suggestion.burmeseWord}
                      </p>
                      <p className="text-xs text-slate-500 truncate">
                        {suggestion.englishWord}
                      </p>
                    </div>
                    <div className="flex items-center gap-1 text-xs font-medium text-teal-800 shrink-0">
                      <span>{suggestion.localSlang[0]?.term}</span>
                      <ArrowUpRight className="w-3.5 h-3.5 text-teal-700" aria-hidden="true" />
                    </div>
                  </button>
                ))}
              </div>
            </section>
          )}
        </div>
      ) : (
        <div className="flex-1 overflow-y-auto divide-y divide-slate-100" data-testid="word-list">
          {entries.map((entry) => {
            const isSelected = entry.id === selectedEntryId;
            const isSaved = savedIdSet.has(entry.id);
            const slangPreview = entry.localSlang
              .slice(0, 2)
              .map((s) => s.term)
              .join(' · ');

            return (
              <button
                key={entry.id}
                type="button"
                onClick={() => onSelectEntry(entry.id)}
                aria-current={isSelected ? 'true' : undefined}
                className={`w-full text-left px-4 py-3.5 min-h-[72px] flex items-center justify-between gap-3 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-teal-700 ${
                  isSelected
                    ? 'bg-teal-50/75'
                    : 'bg-white hover:bg-slate-50/80'
                }`}
              >
                <div className="min-w-0 flex-1">
                  <div className="flex items-baseline gap-2">
                    <span
                      className={`text-[17px] font-semibold burmese-text truncate ${
                        isSelected ? 'text-teal-950' : 'text-slate-900'
                      }`}
                    >
                      {entry.burmeseWord}
                    </span>
                    <span className="text-xs text-slate-400 font-mono truncate">
                      {entry.romanization}
                    </span>
                  </div>
                  <div className="mt-0.5 flex items-center gap-1.5 text-sm text-slate-700 truncate">
                    <span className="font-medium truncate">{entry.englishWord}</span>
                    <span className="text-slate-300" aria-hidden="true">
                      ·
                    </span>
                    <span className="text-xs text-slate-500 shrink-0">{entry.partOfSpeech}</span>
                  </div>
                  <p className="mt-1 text-xs text-teal-800/90 truncate">
                    {slangPreview}
                  </p>
                </div>

                <div className="flex items-center gap-1.5 shrink-0">
                  {isSaved && (
                    <Bookmark
                      className="w-4 h-4 text-amber-600 fill-amber-600"
                      aria-label="Saved"
                    />
                  )}
                  <ChevronRight
                    className={`w-4 h-4 transition-colors ${
                      isSelected ? 'text-teal-700' : 'text-slate-300'
                    }`}
                    aria-hidden="true"
                  />
                </div>
              </button>
            );
          })}
        </div>
      )}
    </aside>
  );
}
