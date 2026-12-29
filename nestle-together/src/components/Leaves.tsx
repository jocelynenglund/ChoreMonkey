import { cn } from '@/lib/utils';

const LEAF =
  'M0 0C16 -28 40 -40 62 -42L58 -20L74 -42C92 -40 106 -33 116 -25L102 -9L124 -18Q140 -8 150 0Q136 10 122 18L98 8L112 27C100 36 86 41 70 42L54 19L56 42C34 38 14 26 0 0Z';

const light = 'hsl(140 62% 27%)';
const dark = 'hsl(143 66% 16%)';

function Leaf({ t, c, v }: { t: string; c: string; v: string }) {
  return (
    <g transform={t}>
      <path d={LEAF} fill={c} />
      <path d="M0 0H138" stroke={v} strokeWidth="3" strokeLinecap="round" />
    </g>
  );
}

// Jungle leaves in two corners of the start page. Decoration only.
export function Leaves({ className, corner }: { className?: string; corner: 'left' | 'right' }) {
  return (
    <svg
      viewBox="0 0 150 200"
      className={cn('pointer-events-none absolute top-0 h-48 w-36 sm:h-64 sm:w-48', corner === 'left' ? 'left-0' : 'right-0 -scale-x-100', className)}
      aria-hidden="true"
      focusable="false"
    >
      <Leaf t="translate(-12 96) rotate(28) scale(.95)" c={light} v={dark} />
      <Leaf t="translate(-22 150) rotate(-6) scale(.8)" c={dark} v={light} />
      <Leaf t="translate(30 -40) rotate(80) scale(.55)" c={light} v={dark} />
    </svg>
  );
}
