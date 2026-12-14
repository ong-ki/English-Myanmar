import { Bookmark, BookOpen, Code2 } from 'lucide-react';
import { ActiveTab } from './useDictionaryViewModel';

interface MobileBottomNavProps {
  activeTab: ActiveTab;
  savedCount: number;
  onTabChange: (tab: ActiveTab) => void;
}

export function MobileBottomNav({
  activeTab,
  savedCount,
  onTabChange,
}: MobileBottomNavProps) {
  return (
    <nav
      aria-label="Mobile navigation"
      className="md:hidden fixed bottom-0 left-0 right-0 z-40 h-[60px] bg-white/95 backdrop-blur-md border-t border-slate-200/90"
    >
      <div className="grid grid-cols-3 h-full">
        <button
          type="button"
          onClick={() => onTabChange('dictionary')}
          aria-current={activeTab === 'dictionary' ? 'page' : undefined}
          className={`flex flex-col items-center justify-center gap-0.5 min-h-[44px] transition-colors ${
            activeTab === 'dictionary' ? 'text-teal-700' : 'text-slate-500 hover:text-slate-800'
          }`}
        >
          <BookOpen className="w-5 h-5" aria-hidden="true" />
          <span className="text-[11px] font-medium">Dictionary</span>
        </button>

        <button
          type="button"
          onClick={() => onTabChange('saved')}
          aria-current={activeTab === 'saved' ? 'page' : undefined}
          className={`flex flex-col items-center justify-center gap-0.5 min-h-[44px] transition-colors ${
            activeTab === 'saved' ? 'text-teal-700' : 'text-slate-500 hover:text-slate-800'
          }`}
        >
          <Bookmark className="w-5 h-5" aria-hidden="true" />
          <span className="text-[11px] font-medium tabular-nums">
            Saved{savedCount > 0 ? ` (${savedCount})` : ''}
          </span>
        </button>

        <button
          type="button"
          onClick={() => onTabChange('android')}
          aria-current={activeTab === 'android' ? 'page' : undefined}
          className={`flex flex-col items-center justify-center gap-0.5 min-h-[44px] transition-colors ${
            activeTab === 'android' ? 'text-teal-700' : 'text-slate-500 hover:text-slate-800'
          }`}
        >
          <Code2 className="w-5 h-5" aria-hidden="true" />
          <span className="text-[11px] font-medium">Android</span>
        </button>
      </div>
    </nav>
  );
}
