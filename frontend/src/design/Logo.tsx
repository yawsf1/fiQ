import { cx } from './cx'

/** The rooster of the landing page, close up: the one who wakes the neighbourhood. `public/favicon.svg` is the same drawing. */
export function RoosterMark({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 64 64" className={className} aria-hidden="true">
      <rect width="64" height="64" rx="7" fill="#0a3f8f" />
      <g stroke="#0b1b33" strokeWidth="2.6" strokeLinecap="round" strokeLinejoin="round">
        <path d="M22 17c-4-6-1-11 4-10 1-6 8-7 10-2 4-4 10-1 8 4 4 0 5 4 3 8" fill="#ee5a43" />
        <path d="M11 64c5-13 6-21 7-30 2-12 9-19 18-18 10 1 15 8 14 17-1 11-4 17 1 31z" fill="#fff" />
        <path d="M49 25l12 6-12 5z" fill="#ffc247" />
        <path d="M46 38c4 3 4 10-1 11-5 0-6-6-3-10z" fill="#ee5a43" />
        <path d="M13 57c5 4 8 1 11 5 3-4 6-3 9 1 3-5 6-4 10-8" fill="none" />
      </g>
      <circle cx="38" cy="28" r="2.8" fill="#0b1b33" />
    </svg>
  )
}

export function Logo({ className }: { className?: string }) {
  return (
    <span className={cx('inline-flex items-center gap-2.5', className)}>
      <RoosterMark className="size-8.5" />
      <span className="font-display text-[1.3rem] font-bold leading-none tracking-tight">fiQ</span>
    </span>
  )
}
