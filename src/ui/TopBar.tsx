import { Shuffle } from 'lucide-react';
import { ActiveTab } from './useDictionaryViewModel';

interface TopBarProps {
  activeTab: ActiveTab;
  savedCount: number;
  onTabChange: (tab: ActiveTab) => void;
  onRandomWord: () => void;
}

export function TopBar({
  activeTab,
  savedCount,
  onTabChange,
  onRandomWord,
}: TopBarProps) {
  return (
    <header className="sticky top-0 z-30 h-[52px] md:h-16 bg-white/95 backdrop-blur-md border-b border-slate-200/80">
      <div className="max-w-7xl mx-auto h-full px-4 sm:px-6 flex items-center justify-between gap-8">
        <button
          type="button"
          onClick={() => onTabChange('dictionary')}
          className="font-display text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-700 rounded-md"
        >
          MM-Eng Slang
        </button>

        <nav aria-label="Primary navigation" className="hidden md:flex items-center gap-7">
          <button
            type="button"
            onClick={() => onTabChange('dictionary')}
            aria-current={activeTab === 'dictionary' ? 'page' : undefined}
            className={`py-2 text-sm font-medium whitespace-nowrap shrink-0 transition-colors border-b-2 ${
              activeTab === 'dictionary'
                ? 'border-teal-700 text-slate-950'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            Dictionary
          </button>
          <button
            type="button"
            onClick={() => onTabChange('saved')}
            aria-current={activeTab === 'saved' ? 'page' : undefined}
            className={`py-2 text-sm font-medium whitespace-nowrap shrink-0 transition-colors border-b-2 tabular-nums ${
              activeTab === 'saved'
                ? 'border-teal-700 text-slate-950'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            Saved ({savedCount})
          </button>
          <button
            type="button"
            onClick={() => onTabChange('android')}
            aria-current={activeTab === 'android' ? 'page' : undefined}
            className={`py-2 text-sm font-medium whitespace-nowrap shrink-0 transition-colors border-b-2 ${
              activeTab === 'android'
                ? 'border-teal-700 text-slate-950'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            Android Project
          </button>
        </nav>

        <div className="flex items-center shrink-0">
          <button
            type="button"
            onClick={onRandomWord}
            className="inline-flex items-center gap-2 min-h-[40px] px-4 py-2 text-xs sm:text-sm font-semibold text-white bg-teal-700 hover:bg-teal-800 active:scale-[0.98] rounded-xl transition-all whitespace-nowrap shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-teal-700 focus-visible:ring-offset-2"
          >
            <Shuffle className="w-4 h-4" aria-hidden="true" />
            <span>Random Word</span>
          </button>
        </div>
      </div>
    </header>
  );
}
