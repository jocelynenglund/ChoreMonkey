import { cn } from '@/lib/utils';

// The ChoreMonkey mark: the itsyBIT block, ring above a bar, with ears. The bar is a banana.
// public/favicon.svg is the same drawing; the PNG icons are rendered from it.
export function MonkeyMark({ className }: { className?: string }) {
  return (
    <svg viewBox="-20 -16 140 140" className={cn('shrink-0', className)} aria-hidden="true" focusable="false">
      <circle cx="3" cy="44" r="18" fill="#5A3212"/>
      <circle cx="3" cy="44" r="9" fill="#FFE8C2"/>
      <circle cx="97" cy="44" r="18" fill="#5A3212"/>
      <circle cx="97" cy="44" r="9" fill="#FFE8C2"/>
      <rect x="5" y="5" width="90" height="110" rx="18" fill="#5A3212"/>
      <circle cx="50" cy="42" r="21" fill="none" stroke="#FFE8C2" strokeWidth="9"/>
      <path d="M26 82.500Q50 91.500 73 80L77.500 85Q69 99 50 99Q33 99 25.500 86.500Z" fill="#FFD12B" stroke="#FFD12B" strokeWidth="3" strokeLinejoin="round"/>
      <path d="M74.500 82L78 76" fill="none" stroke="#C9971A" strokeWidth="6" strokeLinecap="round"/>
      <path d="M26 84.500L23.500 83" fill="none" stroke="#C9971A" strokeWidth="4.500" strokeLinecap="round"/>
    </svg>
  );
}
