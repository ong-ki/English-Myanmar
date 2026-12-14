import { ArrowRight, Bookmark, Loader2, Trash2, Volume2 } from 'lucide-react';
import { AudioPlaybackState } from '../audio/audioPronunciationManager';
import { DictionaryEntry } from '../domain/models';
import { AudioWaveform } from './AudioWaveform';

interface SavedWordsViewProps {
  savedEntries: DictionaryEntry[];
  audioState: AudioPlaybackState;
  onOpenEntry: (id: number) => void;
  onRemoveSaved: (id: number) => void;
  onSpeak: (
    key: string,
    text: string,
    kind: 'word' | 'slang' | 'sentence',
    audioUrl?: string | null
  ) => void;
  onBrowseDictionary: () => void;
}

export function SavedWordsView({
  savedEntries,
  audioState,
  onOpenEntry,
  onRemoveSaved,
  onSpeak,
  onBrowseDictionary,
}: SavedWordsViewProps) {
  return (
    <section className="max-w-4xl mx-auto">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3 mb-6">
        <div>
          <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-950 tracking-tight">
            Saved Words
          </h1>
          <p className="mt-1 text-sm text-slate-600 tabular-nums">
            {savedEntries.length}{' '}
            {savedEntries.length === 1 ? 'bookmarked expression' : 'bookmarked expressions'} stored locally on this device.
          </p>
        </div>
      </div>

      {savedEntries.length === 0 ? (
        <div className="bg-white border border-slate-200/80 rounded-2xl px-6 py-16 text-center">
          <Bookmark className="w-8 h-8 text-slate-300 mx-auto" aria-hidden="true" />
          <h2 className="mt-4 font-display text-lg font-semibold text-slate-900">
            No saved words yet
          </h2>
          <p className="mt-1.5 text-sm text-slate-500 max-w-md mx-auto">
            Bookmark everyday Burmese expressions and slang notes while browsing so you can review them quickly before real conversations.
          </p>
          <button
            type="button"
            onClick={onBrowseDictionary}
            className="mt-6 inline-flex items-center gap-2 min-h-[44px] px-5 py-2.5 text-sm font-semibold text-white bg-teal-700 hover:bg-teal-800 rounded-xl transition-colors"
          >
            <span>Browse Dictionary</span>
            <ArrowRight className="w-4 h-4" aria-hidden="true" />
          </button>
        </div>
      ) : (
        <div className="bg-white border border-slate-200/80 rounded-2xl divide-y divide-slate-100">
          {savedEntries.map((entry) => {
            const key = `saved-${entry.id}`;
            const isLoading = audioState.activeKey === key && audioState.status === 'loading';
            const isPlaying = audioState.activeKey === key && audioState.status === 'playing';

            return (
              <div
                key={entry.id}
                className="p-5 sm:p-6 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
              >
                <button
                  type="button"
                  onClick={() => onOpenEntry(entry.id)}
                  className="text-left flex-1 min-w-0 group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-700 rounded-lg"
                >
                  <div className="flex flex-wrap items-baseline gap-x-2.5">
                    <span className="text-xl font-bold text-slate-950 group-hover:text-teal-800 transition-colors burmese-text">
                      {entry.burmeseWord}
                    </span>
                    <span className="font-display text-base font-semibold text-teal-800">
                      {entry.englishWord}
                    </span>
                    <span className="text-xs text-slate-500">
                      {entry.partOfSpeech}
                    </span>
                  </div>
                  <p className="mt-1.5 text-sm text-slate-600 line-clamp-2 burmese-text">
                    {entry.localSlang.map((s) => s.term).join(' · ')}
                  </p>
                </button>

                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => onSpeak(key, entry.englishWord, 'word', entry.audioUrl)}
                    aria-label={`Play audio for ${entry.englishWord}`}
                    aria-busy={isLoading}
                    className={`min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl transition-colors ${
                      isPlaying
                        ? 'bg-teal-700 text-white'
                        : 'text-slate-500 hover:text-teal-800 hover:bg-teal-50'
                    }`}
                  >
                    {isLoading ? (
                      <Loader2 className="w-4 h-4 animate-spin" aria-hidden="true" />
                    ) : isPlaying ? (
                      <AudioWaveform />
                    ) : (
                      <Volume2 className="w-4 h-4" aria-hidden="true" />
                    )}
                  </button>
                  <button
                    type="button"
                    onClick={() => onRemoveSaved(entry.id)}
                    aria-label={`Remove ${entry.burmeseWord} from saved`}
                    className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-slate-500 hover:text-rose-700 hover:bg-rose-50 transition-colors"
                  >
                    <Trash2 className="w-4 h-4" aria-hidden="true" />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </section>
  );
}
