export function AudioWaveform({ className = '' }: { className?: string }) {
  return (
    <span
      aria-hidden="true"
      className={`inline-flex items-end gap-[2px] h-3.5 ${className}`}
    >
      <span
        className="w-[2.5px] h-full rounded-full bg-current waveform-bar"
        style={{ animationDelay: '0ms' }}
      />
      <span
        className="w-[2.5px] h-full rounded-full bg-current waveform-bar"
        style={{ animationDelay: '140ms' }}
      />
      <span
        className="w-[2.5px] h-full rounded-full bg-current waveform-bar"
        style={{ animationDelay: '280ms' }}
      />
      <span
        className="w-[2.5px] h-full rounded-full bg-current waveform-bar"
        style={{ animationDelay: '100ms' }}
      />
    </span>
  );
}
