import { useEffect } from 'react';
import { AndroidProjectView } from './ui/AndroidProjectView';
import { EntryDetailPanel } from './ui/EntryDetailPanel';
import { MobileBottomNav } from './ui/MobileBottomNav';
import { SavedWordsView } from './ui/SavedWordsView';
import { TopBar } from './ui/TopBar';
import { useDictionaryViewModel } from './ui/useDictionaryViewModel';
import { WordListPanel } from './ui/WordListPanel';

export default function App() {
  const vm = useDictionaryViewModel();

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (vm.activeTab !== 'dictionary') return;
      const tag = document.activeElement?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA') return;

      if (event.key === 'ArrowDown') {
        event.preventDefault();
        vm.navigateStep(1);
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        vm.navigateStep(-1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [vm.activeTab, vm.navigateStep]);

  const handleTabChange = (tab: typeof vm.activeTab) => {
    vm.setActiveTab(tab);
    if (tab !== 'dictionary') {
      vm.setMobileDetailOpen(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#F8F9FA] text-slate-900 pb-20 md:pb-12">
      <TopBar
        activeTab={vm.activeTab}
        savedCount={vm.savedEntries.length}
        onTabChange={handleTabChange}
        onRandomWord={vm.pickRandomEntry}
      />

      <main className="max-w-7xl mx-auto px-4 sm:px-6 pt-5 sm:pt-7">
        {vm.activeTab === 'dictionary' && (
          <div className="grid grid-cols-1 lg:grid-cols-[380px_minmax(0,1fr)] gap-6 items-start">
            <div className={vm.mobileDetailOpen ? 'hidden lg:block' : 'block'}>
              <WordListPanel
                entries={vm.filteredEntries}
                liveSuggestions={vm.liveSuggestions}
                similarMatch={vm.similarMatch}
                allMatchesIgnoringPosCount={vm.allMatchesIgnoringPosCount}
                savedEntries={vm.savedEntries}
                recentSearches={vm.recentSearches}
                totalCount={vm.allEntries.length}
                selectedEntryId={vm.selectedEntryId}
                savedIdSet={vm.savedIdSet}
                query={vm.query}
                partOfSpeech={vm.partOfSpeech}
                partsOfSpeech={vm.partsOfSpeech}
                isOffline={vm.isOffline}
                onQueryChange={vm.setQuery}
                onSubmitSearch={vm.submitSearch}
                onSelectSuggestion={vm.selectSuggestion}
                onApplyRecentSearch={vm.applyRecentSearch}
                onClearRecentSearches={vm.clearRecentSearches}
                onPartOfSpeechChange={vm.setPartOfSpeech}
                onSelectEntry={(id) => vm.selectEntry(id, true)}
                onClearFilters={vm.clearFilters}
              />
            </div>

            <div className={vm.mobileDetailOpen ? 'block' : 'hidden lg:block'}>
              <EntryDetailPanel
                entry={vm.selectedEntry}
                totalCount={vm.allEntries.length}
                isSaved={vm.selectedEntry ? vm.savedIdSet.has(vm.selectedEntry.id) : false}
                isOffline={vm.isOffline}
                speechRate={vm.speechRate}
                audioState={vm.audioState}
                showMobileBack={vm.mobileDetailOpen}
                onMobileBack={() => vm.setMobileDetailOpen(false)}
                onToggleSave={vm.toggleSave}
                onToggleSpeechRate={vm.toggleSpeechRate}
                onSpeak={vm.speak}
                onDismissAudioError={vm.dismissAudioError}
                onNavigateStep={vm.navigateStep}
              />
            </div>
          </div>
        )}

        {vm.activeTab === 'saved' && (
          <SavedWordsView
            savedEntries={vm.savedEntries}
            audioState={vm.audioState}
            onOpenEntry={vm.openSavedEntry}
            onRemoveSaved={vm.toggleSave}
            onSpeak={vm.speak}
            onBrowseDictionary={() => handleTabChange('dictionary')}
          />
        )}

        {vm.activeTab === 'android' && <AndroidProjectView />}
      </main>

      <MobileBottomNav
        activeTab={vm.activeTab}
        savedCount={vm.savedEntries.length}
        onTabChange={handleTabChange}
      />
    </div>
  );
}
