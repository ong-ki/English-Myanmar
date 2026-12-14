import { useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  ArrowRight,
  Bookmark,
  Check,
  Copy,
  Gauge,
  Loader2,
  Volume2,
  WifiOff,
  X,
} from 'lucide-react';
import { AudioPlaybackState } from '../audio/audioPronunciationManager';
import { DictionaryEntry } from '../domain/models';
import { AudioWaveform } from './AudioWaveform';

interface EntryDetailPanelProps {
  entry: DictionaryEntry | null;
  totalCount: number;
  isSaved: boolean;
  isOffline?: boolean;
  speechRate: 1.0 | 0.75;
  audioState: AudioPlaybackState;
  showMobileBack: boolean;
  onMobileBack: () => void;
  onToggleSave: (id: number) => void;
  onToggleSpeechRate: () => void;
  onSpeak: (
    key: string,
    text: string,
    kind: 'word' | 'slang' | 'sentence',
    audioUrl?: string | null
  ) => void;
  onDismissAudioError: () => void;
  onNavigateStep: (delta: -1 | 1) => void;
}

function renderHighlightedSentence(sentence: string, highlight?: string) {
  if (!highlight) return sentence;
  const idx = sentence.toLowerCase().indexOf(highlight.toLowerCase());
  if (idx === -1) return sentence;

  const before = sentence.slice(0, idx);
  const match = sentence.slice(idx, idx + highlight.length);
  const after = sentence.slice(idx + highlight.length);

  return (
    <>
      {before}
      <span className="font-semibold text-teal-800 underline decoration-teal-300 decoration-2 underline-offset-4">
        {match}
      </span>
      {after}
    </>
  );
}

export function EntryDetailPanel({
  entry,
  totalCount,
  isSaved,
  isOffline = false,
  speechRate,
  audioState,
  showMobileBack,
  onMobileBack,
  onToggleSave,
  onToggleSpeechRate,
  onSpeak,
  onDismissAudioError,
  onNavigateStep,
}: EntryDetailPanelProps) {
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  if (!entry) {
    return (
      <section className="bg-white border border-slate-200/80 rounded-2xl p-8 text-center">
        <p className="text-slate-600">Select a word from the list to inspect its meanings and slang.</p>
      </section>
    );
  }

  const headwordAudioKey = `headword-${entry.id}`;
  const isLoadingHeadword =
    audioState.activeKey === headwordAudioKey && audioState.status === 'loading';
  const isPlayingHeadword =
    audioState.activeKey === headwordAudioKey && audioState.status === 'playing';

  const handleCopyText = (key: string, text: string) => {
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(text).catch(() => {});
    }
    setCopiedKey(key);
    globalThis.setTimeout(() => {
      setCopiedKey((current) => (current === key ? null : current));
    }, 1800);
  };

  return (
    <article
      aria-label={`Word detail for ${entry.burmeseWord}`}
      className="bg-white border border-slate-200/80 rounded-2xl p-5 sm:p-8 lg:p-10"
      data-testid="entry-detail"
    >
      {showMobileBack && (
        <div className="mb-4 lg:hidden">
          <button
            type="button"
            onClick={onMobileBack}
            className="inline-flex items-center gap-2 min-h-[44px] px-3 -ml-3 text-sm font-medium text-teal-800 hover:text-teal-950 rounded-xl transition-colors"
          >
            <ArrowLeft className="w-4 h-4" aria-hidden="true" />
            <span>Back to search</span>
          </button>
        </div>
      )}

      {/* Word Detail Header */}
      <header className="pb-8 border-b border-slate-200/80">
        <div className="flex flex-wrap items-center gap-2 text-xs font-medium text-slate-500 tabular-nums">
          <span className="font-semibold text-teal-800">{entry.partOfSpeech}</span>
          <span aria-hidden="true">·</span>
          <span className="font-mono text-slate-600">/{entry.romanization}/</span>
          <span aria-hidden="true">·</span>
          <span>
            Entry {String(entry.id).padStart(2, '0')} of {String(totalCount).padStart(2, '0')}
          </span>
        </div>

        <div className="mt-3 flex flex-col sm:flex-row sm:items-start sm:justify-between gap-5">
          <div className="space-y-1.5">
            <h1 className="text-3xl sm:text-4xl font-bold text-slate-950 burmese-text [text-wrap:balance]">
              {entry.burmeseWord}
            </h1>
            <p className="font-display text-xl sm:text-2xl font-semibold text-teal-800 tracking-tight">
              {entry.englishWord}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={() =>
                onSpeak(headwordAudioKey, entry.englishWord, 'word', entry.audioUrl)
              }
              aria-label={`Play audio for ${entry.englishWord}`}
              aria-busy={isLoadingHeadword}
              className={`inline-flex items-center gap-2 min-h-[44px] px-5 py-2.5 text-sm font-semibold rounded-xl transition-all whitespace-nowrap shrink-0 ${
                isPlayingHeadword
                  ? 'bg-teal-900 text-white'
                  : 'bg-teal-700 hover:bg-teal-800 text-white'
              }`}
            >
              {isLoadingHeadword ? (
                <>
                  <Loader2 className="w-4 h-4 animate-spin" aria-hidden="true" />
                  <span>Loading...</span>
                </>
              ) : isPlayingHeadword ? (
                <>
                  <AudioWaveform />
                  <span>Playing</span>
                </>
              ) : (
                <>
                  <Volume2 className="w-4 h-4" aria-hidden="true" />
                  <span>Play Audio</span>
                </>
              )}
            </button>

            <button
              type="button"
              onClick={onToggleSpeechRate}
              aria-label={`Toggle playback speed, currently ${speechRate}x`}
              className="inline-flex items-center gap-1.5 min-h-[44px] px-3.5 py-2 text-sm font-medium text-slate-700 bg-slate-100 hover:bg-slate-200/80 rounded-xl transition-colors whitespace-nowrap shrink-0 tabular-nums"
            >
              <Gauge className="w-4 h-4 text-slate-500" aria-hidden="true" />
              <span>{speechRate === 1.0 ? '1.0x' : '0.75x'}</span>
            </button>

            <button
              type="button"
              onClick={() => onToggleSave(entry.id)}
              aria-pressed={isSaved}
              aria-label={
                isSaved
                  ? `Remove ${entry.burmeseWord} from bookmarks`
                  : `Bookmark ${entry.burmeseWord}`
              }
              className={`inline-flex items-center gap-2 min-h-[44px] px-4 py-2 text-sm font-medium rounded-xl border transition-colors whitespace-nowrap shrink-0 ${
                isSaved
                  ? 'border-amber-300 bg-amber-50 text-amber-900 hover:bg-amber-100'
                  : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
              }`}
            >
              <Bookmark
                className={`w-4 h-4 ${isSaved ? 'fill-amber-600 text-amber-600' : 'text-slate-500'}`}
                aria-hidden="true"
              />
              <span>{isSaved ? 'Saved' : 'Save'}</span>
            </button>
          </div>
        </div>

        {/* Subtle Audio Source / Fallback / Error Feedback */}
        {audioState.status === 'playing' && audioState.sourceLabel && (
          <div
            role="status"
            aria-live="polite"
            className={`mt-4 inline-flex items-center gap-2 text-xs font-medium ${
              audioState.source === 'offline-fallback'
                ? 'text-amber-800'
                : 'text-teal-800'
            }`}
          >
            {audioState.source === 'offline-fallback' ? (
              <WifiOff className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
            ) : (
              <AudioWaveform className="h-3" />
            )}
            <span>{audioState.sourceLabel}</span>
          </div>
        )}

        {audioState.status === 'error' && audioState.errorMessage && (
          <div
            role="alert"
            className="mt-4 flex items-center justify-between gap-3 px-3.5 py-2.5 rounded-xl bg-rose-50 border border-rose-200/80 text-xs text-rose-800"
          >
            <div className="flex items-center gap-2">
              <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
              <span>{audioState.errorMessage}</span>
            </div>
            <button
              type="button"
              onClick={onDismissAudioError}
              aria-label="Dismiss audio error"
              className="p-1 hover:bg-rose-100 rounded-md transition-colors"
            >
              <X className="w-3.5 h-3.5" aria-hidden="true" />
            </button>
          </div>
        )}
        {isOffline && (
          <div
            role="status"
            aria-live="polite"
            className="mt-4 inline-flex items-center gap-2 text-xs font-medium text-amber-800"
          >
            <WifiOff className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
            <span>Offline mode · Cached MP3s and enhanced device voice remain available</span>
          </div>
        )}
      </header>

      {/* Section 1: Meaning & Usage */}
      <section aria-labelledby="section-meaning-usage" className="py-8 space-y-5 border-b border-slate-200/80">
        <h2
          id="section-meaning-usage"
          className="font-display text-lg font-semibold text-slate-950 tracking-tight"
        >
          01. Meaning &amp; Usage
        </h2>

        <p className="text-[15px] sm:text-base text-slate-800 burmese-text max-w-3xl">
          {entry.meaning}
        </p>

        <div className="bg-slate-50/90 border border-slate-200/75 rounded-2xl p-5">
          <h3 className="font-display text-sm font-semibold text-slate-900 tracking-tight">
            How Native Speakers Use It
          </h3>
          <p className="mt-2 text-sm sm:text-[15px] text-slate-700 burmese-text max-w-3xl">
            {entry.usageNote}
          </p>
        </div>
      </section>

      {/* Section 2: Local Slang & Conversational */}
      <section aria-labelledby="section-slang" className="py-8 space-y-5 border-b border-slate-200/80">
        <div className="flex items-baseline justify-between gap-4">
          <h2
            id="section-slang"
            className="font-display text-lg font-semibold text-slate-950 tracking-tight"
          >
            02. Local Slang &amp; Conversational
          </h2>
          <span className="text-xs text-slate-500 tabular-nums shrink-0">
            {entry.localSlang.length} expressions
          </span>
        </div>

        {/* Formal vs. Casual/Slang Comparison Strip */}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 bg-slate-50/90 border border-slate-200/80 rounded-2xl p-4 sm:p-5">
          <div>
            <p className="text-xs font-medium text-slate-500">Formal / Standard English</p>
            <p className="mt-1 font-display text-base font-semibold text-slate-900">
              {entry.englishWord}
            </p>
          </div>
          <div className="sm:border-l sm:border-slate-200/90 sm:pl-4">
            <p className="text-xs font-medium text-teal-800">Casual / Local Slang</p>
            <p className="mt-1 font-display text-base font-semibold text-teal-800">
              {entry.localSlang.map((s) => s.term).join(' · ')}
            </p>
          </div>
        </div>

        {/* Styled Slang Expression Cards */}
        <div className="grid grid-cols-1 gap-3.5">
          {entry.localSlang.map((item) => {
            const slangKey = `slang-${entry.id}-${item.term}`;
            const copyKey = `copy-slang-${entry.id}-${item.term}`;
            const isLoading =
              audioState.activeKey === slangKey && audioState.status === 'loading';
            const isPlaying =
              audioState.activeKey === slangKey && audioState.status === 'playing';
            const isCopied = copiedKey === copyKey;

            return (
              <div
                key={item.term}
                className="p-4 sm:p-5 rounded-2xl border border-slate-200/80 bg-white flex flex-col sm:flex-row sm:items-start sm:justify-between gap-4"
              >
                <div className="space-y-1.5 min-w-0">
                  <div className="flex flex-wrap items-baseline gap-x-2.5 gap-y-0.5">
                    <span className="font-display text-lg font-semibold text-teal-800">
                      {item.term}
                    </span>
                    <span className="text-xs font-medium text-slate-500">
                      {item.register}
                    </span>
                  </div>
                  <p className="text-sm text-slate-700 leading-relaxed max-w-2xl">
                    {item.context}
                  </p>
                  <p className="text-sm text-slate-600 burmese-text max-w-2xl">
                    {item.burmeseNote}
                  </p>
                </div>

                <div className="flex items-center gap-1.5 shrink-0">
                  <button
                    type="button"
                    onClick={() => handleCopyText(copyKey, item.term)}
                    aria-label={`Copy slang phrase ${item.term}`}
                    className="inline-flex items-center gap-1.5 min-h-[40px] px-3 py-1.5 text-xs font-medium text-slate-600 hover:text-slate-950 bg-slate-50 hover:bg-slate-100 rounded-xl transition-colors whitespace-nowrap"
                  >
                    {isCopied ? (
                      <>
                        <Check className="w-3.5 h-3.5 text-teal-700" aria-hidden="true" />
                        <span className="text-teal-800">Copied</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" aria-hidden="true" />
                        <span>Copy</span>
                      </>
                    )}
                  </button>

                  <button
                    type="button"
                    onClick={() => onSpeak(slangKey, item.term, 'slang')}
                    aria-label={`Play audio for slang term ${item.term}`}
                    aria-busy={isLoading}
                    className={`min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl transition-colors shrink-0 ${
                      isPlaying
                        ? 'bg-teal-700 text-white'
                        : 'text-slate-600 bg-slate-50 hover:text-teal-800 hover:bg-teal-50'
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
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* Section 3: Practical Sentences */}
      <section aria-labelledby="section-examples" className="pt-8 space-y-5">
        <div className="flex items-baseline justify-between gap-4">
          <h2
            id="section-examples"
            className="font-display text-lg font-semibold text-slate-950 tracking-tight"
          >
            03. Practical Sentences
          </h2>
          <span className="text-xs text-slate-500 tabular-nums shrink-0">
            {entry.exampleSentences.length} real-life examples
          </span>
        </div>

        <div className="space-y-4">
          {entry.exampleSentences.map((sentence, idx) => {
            const sentenceKey = `sentence-${entry.id}-${idx}`;
            const copyKey = `copy-sentence-${entry.id}-${idx}`;
            const isLoading =
              audioState.activeKey === sentenceKey && audioState.status === 'loading';
            const isPlaying =
              audioState.activeKey === sentenceKey && audioState.status === 'playing';
            const isCopied = copiedKey === copyKey;

            return (
              <div
                key={idx}
                className="p-4 sm:p-5 rounded-2xl border border-slate-200/80 bg-slate-50/50 space-y-3"
              >
                <div className="space-y-2">
                  <p className="text-[15px] sm:text-base text-slate-950 font-medium leading-relaxed max-w-2xl">
                    &ldquo;{renderHighlightedSentence(sentence.english, sentence.slangHighlight)}&rdquo;
                  </p>
                  <p className="text-sm sm:text-[15px] text-slate-600 burmese-text max-w-2xl">
                    {sentence.burmese}
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2 pt-1">
                  <button
                    type="button"
                    onClick={() => onSpeak(sentenceKey, sentence.english, 'sentence')}
                    aria-label={`Play audio for example sentence ${idx + 1}`}
                    aria-busy={isLoading}
                    className={`inline-flex items-center gap-2 min-h-[40px] px-3.5 py-1.5 text-xs font-semibold rounded-xl transition-colors whitespace-nowrap ${
                      isPlaying
                        ? 'bg-teal-800 text-white'
                        : 'bg-white border border-slate-200 text-teal-800 hover:bg-teal-50 hover:border-teal-200'
                    }`}
                  >
                    {isLoading ? (
                      <>
                        <Loader2 className="w-3.5 h-3.5 animate-spin" aria-hidden="true" />
                        <span>Loading...</span>
                      </>
                    ) : isPlaying ? (
                      <>
                        <AudioWaveform className="h-3" />
                        <span>Playing</span>
                      </>
                    ) : (
                      <>
                        <Volume2 className="w-3.5 h-3.5" aria-hidden="true" />
                        <span>Play Audio</span>
                      </>
                    )}
                  </button>

                  <button
                    type="button"
                    onClick={() =>
                      handleCopyText(copyKey, `${sentence.english}\n${sentence.burmese}`)
                    }
                    aria-label={`Copy example sentence ${idx + 1}`}
                    className="inline-flex items-center gap-1.5 min-h-[40px] px-3 py-1.5 text-xs font-medium text-slate-600 hover:text-slate-950 hover:bg-slate-200/60 rounded-xl transition-colors whitespace-nowrap"
                  >
                    {isCopied ? (
                      <>
                        <Check className="w-3.5 h-3.5 text-teal-700" aria-hidden="true" />
                        <span className="text-teal-800">Copied</span>
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" aria-hidden="true" />
                        <span>Copy</span>
                      </>
                    )}
                  </button>

                  {isPlaying && audioState.sourceLabel && (
                    <span
                      role="status"
                      aria-live="polite"
                      className={`inline-flex items-center gap-1.5 text-xs font-medium ml-1 ${
                        audioState.source === 'offline-fallback'
                          ? 'text-amber-800'
                          : 'text-teal-800'
                      }`}
                    >
                      {audioState.source === 'offline-fallback' && (
                        <WifiOff className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                      )}
                      <span>{audioState.sourceLabel}</span>
                    </span>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* Previous / Next Entry Footer Controls */}
      <div className="mt-8 pt-6 border-t border-slate-200/80 flex items-center justify-between gap-4">
        <button
          type="button"
          onClick={() => onNavigateStep(-1)}
          className="inline-flex items-center gap-2 min-h-[44px] px-4 py-2 text-sm font-medium text-slate-700 hover:text-slate-950 hover:bg-slate-100 rounded-xl transition-colors whitespace-nowrap"
        >
          <ArrowLeft className="w-4 h-4" aria-hidden="true" />
          <span>Previous entry</span>
        </button>

        <button
          type="button"
          onClick={() => onNavigateStep(1)}
          className="inline-flex items-center gap-2 min-h-[44px] px-4 py-2 text-sm font-medium text-slate-700 hover:text-slate-950 hover:bg-slate-100 rounded-xl transition-colors whitespace-nowrap"
        >
          <span>Next entry</span>
          <ArrowRight className="w-4 h-4" aria-hidden="true" />
        </button>
      </div>
    </article>
  );
}
