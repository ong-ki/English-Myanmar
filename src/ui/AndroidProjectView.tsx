import { useMemo, useState } from 'react';
import { Check, Copy, FileCode2, FolderTree } from 'lucide-react';
import { ANDROID_PROJECT_FILES, AndroidProjectFile } from '../data/androidProjectFiles';

type PackageFilter = 'all' | AndroidProjectFile['pkg'];

const PACKAGE_LABELS: Record<PackageFilter, string> = {
  all: 'All files',
  domain: 'domain',
  data: 'data',
  audio: 'audio',
  ui: 'ui',
  config: 'gradle & assets',
};

export function AndroidProjectView() {
  const [pkgFilter, setPkgFilter] = useState<PackageFilter>('all');
  const [selectedId, setSelectedId] = useState<string>(ANDROID_PROJECT_FILES[0].id);
  const [copied, setCopied] = useState(false);

  const visibleFiles = useMemo(() => {
    if (pkgFilter === 'all') return ANDROID_PROJECT_FILES;
    return ANDROID_PROJECT_FILES.filter((file) => file.pkg === pkgFilter);
  }, [pkgFilter]);

  const activeFile = useMemo(() => {
    return (
      visibleFiles.find((file) => file.id === selectedId) ??
      visibleFiles[0] ??
      ANDROID_PROJECT_FILES[0]
    );
  }, [visibleFiles, selectedId]);

  const handleCopy = () => {
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(activeFile.content).catch(() => {});
    }
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
  };

  return (
    <section className="space-y-6">
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-950 tracking-tight">
            Android Kotlin &amp; Compose Project
          </h1>
          <p className="mt-1.5 text-sm text-slate-600 max-w-2xl">
            Complete MVVM Android codebase under <span className="font-mono text-slate-800">/android/</span> featuring <span className="font-mono text-slate-800">data</span>, <span className="font-mono text-slate-800">domain</span>, <span className="font-mono text-slate-800">ui</span>, and <span className="font-mono text-slate-800">audio</span> packages, Room database with indexed Burmese search, 20-entry JSON seed, and Material 3 typography tuned for 1.6x Burmese line height.
          </p>
        </div>

        <div
          role="group"
          aria-label="Filter Android packages"
          className="flex items-center gap-1 p-1 bg-slate-100 rounded-xl overflow-x-auto self-start md:self-auto"
        >
          {(Object.keys(PACKAGE_LABELS) as PackageFilter[]).map((key) => {
            const active = pkgFilter === key;
            return (
              <button
                key={key}
                type="button"
                onClick={() => setPkgFilter(key)}
                aria-pressed={active}
                className={`px-3 py-1.5 min-h-[36px] text-xs font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 ${
                  active ? 'bg-white text-slate-950 shadow-xs' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {PACKAGE_LABELS[key]}
              </button>
            );
          })}
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-[320px_minmax(0,1fr)] gap-6 items-start">
        <aside
          aria-label="Android project files"
          className="bg-white border border-slate-200/80 rounded-2xl overflow-hidden"
        >
          <div className="px-4 py-3 border-b border-slate-100 flex items-center justify-between text-xs font-semibold text-slate-600">
            <span className="inline-flex items-center gap-2">
              <FolderTree className="w-4 h-4 text-teal-700" aria-hidden="true" />
              <span>android/ project tree</span>
            </span>
            <span className="tabular-nums text-slate-400">{visibleFiles.length} files</span>
          </div>

          <div className="divide-y divide-slate-100 max-h-[580px] overflow-y-auto">
            {visibleFiles.map((file) => {
              const isSelected = file.id === activeFile.id;
              return (
                <button
                  key={file.id}
                  type="button"
                  onClick={() => setSelectedId(file.id)}
                  aria-current={isSelected ? 'true' : undefined}
                  className={`w-full text-left px-4 py-3 min-h-[56px] transition-colors ${
                    isSelected
                      ? 'bg-teal-50 ring-1 ring-inset ring-teal-200/80'
                      : 'bg-white hover:bg-slate-50'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span
                      className={`font-mono text-xs truncate ${
                        isSelected ? 'font-semibold text-teal-900' : 'font-medium text-slate-800'
                      }`}
                    >
                      {file.name}
                    </span>
                    <span
                      className={`text-[11px] shrink-0 ${
                        isSelected ? 'text-teal-700 font-medium' : 'text-slate-400'
                      }`}
                    >
                      {file.pkg}
                    </span>
                  </div>
                  <p className="mt-1 text-xs text-slate-500 line-clamp-1">{file.summary}</p>
                </button>
              );
            })}
          </div>
        </aside>

        <div className="bg-slate-950 text-slate-100 border border-slate-800 rounded-2xl overflow-hidden">
          <div className="px-4 sm:px-5 py-3.5 border-b border-slate-800 flex flex-wrap items-center justify-between gap-3 bg-slate-900/70">
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <FileCode2 className="w-4 h-4 text-teal-400 shrink-0" aria-hidden="true" />
                <span className="font-mono text-xs sm:text-sm font-medium text-slate-100 truncate">
                  android/{activeFile.path}
                </span>
              </div>
              <p className="mt-0.5 text-xs text-slate-400">{activeFile.summary}</p>
            </div>

            <button
              type="button"
              onClick={handleCopy}
              className="inline-flex items-center gap-1.5 min-h-[38px] px-3.5 py-1.5 text-xs font-medium text-slate-100 bg-slate-800 hover:bg-slate-700 rounded-lg transition-colors whitespace-nowrap shrink-0"
            >
              {copied ? (
                <>
                  <Check className="w-3.5 h-3.5 text-teal-400" aria-hidden="true" />
                  <span>Copied</span>
                </>
              ) : (
                <>
                  <Copy className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>Copy file</span>
                </>
              )}
            </button>
          </div>

          <pre className="p-4 sm:p-5 text-xs sm:text-[13px] leading-relaxed font-mono text-slate-200 overflow-x-auto max-h-[600px] overflow-y-auto">
            <code>{activeFile.content}</code>
          </pre>
        </div>
      </div>
    </section>
  );
}
