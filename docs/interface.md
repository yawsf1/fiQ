# Interface

## Idea

A small Moroccan neighbourhood at dawn: one person's report wakes the next house. Light mode is morning, dark mode is the night before. The rooster shows the state in one glance: asleep (nothing found), calm (unsure), crowing (danger). Danger is always said in words too, never by colour alone.

## Rules

1. **One main button per view.** Everything else is secondary or a link.
2. **Answer first.** A result shows the verdict, then what to do, then why.
3. **Say it plainly.** No jargon, no blame, no certainty we do not have.
4. **Motion explains.** It shows cause and effect or that something arrived, and stops under *reduce motion*.

5. **One frame.** Public pages live between two vertical lines, and the navigation bar stops at them. In the app, every box takes the full width of the page padding and starts at the top.
6. **Square and quiet.** Corners are 3 to 4 px, boxes have a thin border instead of a shadow, and the accent is blue.

## Tokens and components

| File | Holds |
|---|---|
| [`tokens.css`](../frontend/src/design/tokens.css) | Every colour and shadow, light and dark |
| [`index.css`](../frontend/src/design/index.css) | Type, radii, layers, base styles, focus ring, scrollbars |
| [`ui.tsx`](../frontend/src/design/ui.tsx) | Button, Field, Input, Select, Panel, Stat, Choices, Segmented, Switch, Checkbox, Dialog, Confirm, Menu, Table, Pagination, Meter, EmptyState, ErrorState, Loaded |
| `DateTime.tsx`, `BarChart.tsx`, `toast.tsx` | Date picker, accessible chart with a table view, messages |
| `Medina.tsx`, `Rooster.tsx` | Drawings made of SVG |

The logo is the head of the same rooster (`Logo.tsx`, `favicon.svg`, the app icons and the emails). Text links use the `link` class: ink on a line of highlighter that fills on hover. Never blue underlined text.

Feature code uses token classes (`bg-surface`, `text-ink-2`, `text-danger`), never raw colours. Headings use Alexandria and text uses Readex Pro. Both families cover Latin and Arabic, so every language looks alike. Fonts are served with the app.

## Structure

`src/features/<area>` holds pages, `src/lib` the API client, session, forms and formatting, `src/design` the components, and `src/contracts` generated types. Server data lives in TanStack Query only. Every page loads on demand except the landing page.

Navigation: a short sidebar per workspace (personal, organisation, administration), bottom bar on phones, one button that lists the sections of an organisation there, and <kbd>Ctrl</kbd> <kbd>K</kbd> to jump anywhere once signed in.

## Languages

Moroccan Darija (`ary`) and Arabic (both right to left), French and English. All wording is in one file, [`messages.txt`](../frontend/src/locales/messages.txt), one row per message:

```
key|English|Français|العربية|الدارجة
```

- `npm run locales` writes the JSON files and fails on a missing cell or an unknown key. It also takes the error wording from the backend so each error is written once.
- Plurals use `_one`, `_two`, `_few`, `_many`, `_other`. A `-` means the form does not exist in that language.
- Numbers, dates and currency use `Intl`. Arabic uses Western digits, as is usual in Morocco.
- Darija has its own code (`ary`), which `:lang(ar)` does not match: rules about Arabic letters name both.
- Layout uses logical properties (`ps-`, `me-`, `start-`). Numbers, links and account numbers stay left to right.

- Browsers have no plural rules or relative times for Darija: it borrows the rules of Arabic, and `darijaAgo` writes the times.

To add a language: add a column to `messages.txt`, a properties file in each backend `i18n` folder, an entry in `LANGUAGES`, `boot.js`, `scripts/locales.mjs` and `FiqCommon.LOCALES`, and a migration for `profile.language`.

## Shortcuts to an answer

| Gesture | Where |
|---|---|
| Share → fiQ | `sw.js` keeps the shared text or picture on the phone, `/share` hands it to the check and starts it |
| Paste | One press reads the clipboard and checks it |
| Listen | Reads the verdict and the steps aloud |
| Warn others | A ready text for WhatsApp, without the message that was checked |
| Add to my phone | Asks the browser to install fiQ, or shows four steps for Android and iPhone |
| Open on your phone | A code to scan, while [a public address](operations.md#open-it-on-phones) is open |

## Forms and errors

Form limits come from the backend. `npm run contracts` turns OpenAPI constraints into `constraints.ts`, and `text('RegisterRequest', 'email')` builds the rule. Client and server messages share the same keys, so a problem reads the same wherever it was found. `useApiForm` validates while typing (an error appears after half a second of pause and leaves as soon as it is fixed), submits once, and puts server field errors on their fields. Never validate on blur: the error would move the button away from the pointer.

## Accessibility

Checked by axe on every page in the browser tests: labels, contrast, names, landmarks. Everything works by keyboard, focus moves to the page title after navigation, dialogs return focus, messages are announced, and nothing scrolls sideways from 360 px.

## Drawings

Every page opens with a drawing of its own subject: a family around tea, a radar, a first-aid case, a safe for the keys. All are in [`scenes.tsx`](../frontend/src/design/scenes.tsx), built from the same few pieces (box, cylinder, person, bank, coins) with the colours of the front page, so they follow light and dark by themselves.

- `<PageHead scene="family" …>` puts one beside a title and tints the header. [`tints.ts`](../frontend/src/design/tints.ts) lists the names, and says which drawing goes with each kind of scam and each first-aid situation.
- They are decoration: hidden from screen readers, and still when the device asks for less motion.
- `Figure` draws somebody beside a name. Its colour comes from the id. Nothing about the person is guessed.

## Banks first

The front page, the menu, the prices and the sign-in page speak to banks first. People who work for an organisation land on its dashboard: money stopped, then customers to call. Checking a message stays free and one click away.
