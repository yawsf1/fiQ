/** The neighbourhood's alarm clock, in ink. Its mood always matches the situation on the page. */
export type Mood = 'asleep' | 'calm' | 'crow'

export function Rooster({ mood, className }: { mood: Mood; className?: string }) {
  const crow = mood === 'crow'
  const asleep = mood === 'asleep'
  return (
    <svg
      viewBox="0 0 220 230"
      className={className}
      fill="none"
      stroke="var(--ink)"
      strokeWidth={3.4}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {/* tail */}
      <path
        d="M62 128C34 118 18 92 26 58c10 14 20 20 30 24C44 62 48 40 62 28c0 20 8 36 22 48 2-14 8-24 16-30 2 26 0 44-6 62"
        fill="var(--surface)"
      />
      <path d="M40 78c6 18 14 30 28 38M62 50c4 22 10 38 20 52" />
      {/* body */}
      <path d="M62 126c4 34 28 52 56 50 30-2 46-24 46-54 0-12-4-24-6-34l-34-4c-4 22-30 30-62 42z" fill="var(--surface)" />
      {/* wing */}
      <path d="M84 130c8 22 30 30 52 16-6 2-10 1-14-2 8-1 14-5 18-12-18 4-36 4-56-2z" fill="var(--saffron)" />
      {/* legs */}
      <path d="M106 176v26l-12 8m12-8 12 8m-12-8v10M130 173v29l-12 8m12-8 14 8m-14-8v10" />
      <g
        transform={crow ? 'rotate(-20 140 90)' : asleep ? 'rotate(14 140 96)' : undefined}
        style={{ transition: 'transform .5s var(--ease-out)' }}
      >
        {/* neck + head */}
        <path d="M122 92c4-14 6-24 8-36 2-14 12-22 24-21 13 1 20 11 19 23-1 14-12 18-14 32" fill="var(--surface)" />
        <path d="M120 96c8 6 12 2 16 8 4-5 8-4 12 1 4-6 8-5 13-11" fill="var(--surface)" />
        {/* comb */}
        <path d="M136 41c-6-8-3-16 4-16 0-9 10-12 14-4 5-7 14-3 12 5 6 0 8 6 4 11" fill="#e0553f" />
        {/* eye */}
        {asleep ? <path d="M150 54c3 3 7 3 10 0" /> : <circle cx={155} cy={53} r={3.2} fill="var(--ink)" stroke="none" />}
        {/* beak + wattle */}
        {crow ? <path d="M171 47l21-9-12 15 14 8-22 3" fill="var(--saffron)" /> : <path d="M172 50l20 8-20 6" fill="var(--saffron)" />}
        <path d="M168 66c4 4 4 13-2 14-6 0-7-8-4-13" fill="#e0553f" />
      </g>
      {asleep && (
        <g className="zzz" stroke="var(--note)" strokeWidth={3}>
          <path d="M186 44h10l-10 12h10M202 22h13l-13 15h13" />
        </g>
      )}
      {crow && (
        <g className="crow-lines" stroke="var(--note)" strokeWidth={3.4}>
          <path d="M190 26l10-9M198 42l14-3M196 58l12 5" />
        </g>
      )}
    </svg>
  )
}
