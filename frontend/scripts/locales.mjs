// One row per message (key | en | fr | ar | ary) keeps translations side by side, so a missing one is visible in review and fails the build.
import { readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const root = new URL('../src/', import.meta.url).pathname
const out = { en: {}, fr: {}, ar: {}, ary: {} }
const problems = []
const vars = (s) => [...new Set([...s.matchAll(/{{(\w+)}}/g)].map((m) => m[1]))].sort().join()
readFileSync(join(root, 'locales/messages.txt'), 'utf8')
  .split('\n')
  .forEach((line, i) => {
    if (!line.trim() || line.startsWith('#')) return
    const cells = line.split('|').map((c) => c.trim())
    if (cells.length !== 5 || cells.some((c) => !c)) return problems.push(`line ${i + 1}: expected key|en|fr|ar|ary`)
    const [key, en, fr, ar, ary] = cells
    if (key in out.en) problems.push(`line ${i + 1}: duplicate ${key}`)
    // "One" and "two" are words of their own in Arabic, so those forms may leave the number out.
    const counted = /_(one|two)$/.test(key)
    if (!cells.includes('-') && [fr, ar, ary].some((s) => vars(en) !== vars(s) && !(counted && !vars(s))))
      problems.push(`line ${i + 1}: placeholders differ for ${key}`)
    // '-' marks a plural form that only exists in another language (Arabic has six).
    for (const [lang, text] of [
      ['en', en],
      ['fr', fr],
      ['ar', ar],
      ['ary', ary],
    ])
      if (text !== '-') out[lang][key] = text
  })
for (const messages of Object.values(out))
  for (const key of Object.keys(messages).filter((k) => k.endsWith('_other')))
    for (const form of ['zero', 'one', 'two', 'few', 'many']) messages[key.replace('other', form)] ??= messages[key]
// Error wording has one home: the backend bundles, which the API also uses.
for (const [lang, suffix] of [
  ['en', ''],
  ['fr', '_fr'],
  ['ar', '_ar'],
  ['ary', '_ary'],
]) {
  let text = ''
  try {
    text = readFileSync(join(root, `../../backend/common/src/main/resources/i18n/errors${suffix}.properties`), 'utf8')
    for (const line of text.split('\n')) {
      const m = line.match(/^([\w.]+)\s*=\s*(.+)$/)
      if (m && !(m[1] in out[lang])) out[lang][m[1]] = m[2]
    }
  } catch {
    problems.push(`cannot read backend errors${suffix}.properties`)
  }
}

// Every literal key used in code must exist; every dynamic prefix must match at least one key.
const files = (dir) =>
  readdirSync(dir, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? files(join(dir, e.name)) : /\.tsx?$/.test(e.name) && !/\.test\./.test(e.name) ? [join(dir, e.name)] : [],
  )
const source = files(root).map((f) => [f, readFileSync(f, 'utf8')])
const has = (k) => k in out.en || `${k}_one` in out.en || `${k}_other` in out.en
for (const [f, s] of source) {
  for (const m of s.matchAll(/\bt\(\s*'([\w.-]+)'/g)) if (!has(m[1])) problems.push(`${f.replace(root, '')}: unknown key ${m[1]}`)
  for (const m of s.matchAll(/\bt\(\s*`([\w.-]+)\$\{/g))
    if (!Object.keys(out.en).some((k) => k.startsWith(m[1]))) problems.push(`${f.replace(root, '')}: no key starts with ${m[1]}`)
}
if (process.argv.includes('--unused')) {
  const all = source.map(([, s]) => s).join('\n')
  console.log(
    Object.keys(out.en)
      .filter(
        (k) =>
          !k.startsWith('error.') &&
          !all.includes(`'${k.replace(/_(zero|one|two|few|many|other)$/, '')}'`) &&
          !all.includes('`' + k.split('.').slice(0, -1).join('.') + '.'),
      )
      .join('\n'),
  )
}
if (problems.length) {
  console.error(problems.join('\n'))
  process.exit(1)
}
for (const l of Object.keys(out)) writeFileSync(join(root, `locales/${l}.json`), JSON.stringify(out[l], null, 1) + '\n')
console.log(`${Object.keys(out.en).length} messages in ${Object.keys(out).length} languages`)
