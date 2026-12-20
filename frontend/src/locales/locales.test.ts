import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import ar from './ar.json'
import ary from './ary.json'
import en from './en.json'
import fr from './fr.json'

const all = { en, fr, ar, ary } as Record<string, Record<string, string>>
const base = (k: string) => k.replace(/_(zero|one|two|few|many|other)$/, '')
const slots = (s: string) => [...new Set([...s.matchAll(/{{\s*(\w+)/g)].map((m) => m[1]))].sort().join()
const files = (dir: string): string[] =>
  readdirSync(dir).flatMap((f) => {
    const p = join(dir, f)
    return statSync(p).isDirectory() ? files(p) : /\.tsx?$/.test(p) && !/\.test\.|test-|contracts/.test(p) ? [p] : []
  })

describe('translations', () => {
  const keys = Object.fromEntries(Object.entries(all).map(([l, m]) => [l, new Set(Object.keys(m).map(base))]))
  it.each(['fr', 'ar', 'ary'])('%s says everything English says, and nothing more', (l) => {
    expect([...keys.en!].filter((k) => !keys[l]!.has(k))).toEqual([])
    expect([...keys[l]!].filter((k) => !keys.en!.has(k))).toEqual([])
  })
  it('no message is empty', () => {
    for (const [l, m] of Object.entries(all))
      expect(
        Object.keys(m)
          .filter((k) => !m[k]!.trim())
          .map((k) => l + k),
      ).toEqual([])
  })
  it('values inserted into a message are known in English too', () => {
    const wrong = ['fr', 'ar', 'ary'].flatMap((l) =>
      Object.entries(all[l]!)
        .filter(([k]) => k in en && !/_(one|two|zero)$/.test(k))
        .filter(([k, v]) => slots(v) !== slots(all.en![k]!))
        .map(([k]) => `${l}:${k}`),
    )
    expect(wrong).toEqual([])
  })
  it('every literal key used in the code exists', () => {
    const used = files('src').flatMap((f) => [...readFileSync(f, 'utf8').matchAll(/\bt\(\s*'([^']+)'/g)].map((m) => m[1]!))
    expect(used.length).toBeGreaterThan(300)
    expect([...new Set(used)].filter((k) => !keys.en!.has(k))).toEqual([])
  })
  it('every scam in the library has a name in every language', () => {
    const library = readFileSync('../backend/common/src/main/resources/library/scams.txt', 'utf8')
    const families = [...new Set([...library.matchAll(/^@ ([\w-]+)/gm)].map((m) => m[1]!))]
    expect(families.length).toBeGreaterThan(50)
    for (const m of Object.values(all)) expect(families.filter((f) => !m[`scam.${f}`])).toEqual([])
  })
  it('every question fiQ recognises has a checked answer in every language', () => {
    const questions = readFileSync('../backend/common/src/main/resources/library/questions.txt', 'utf8')
    const topics = [...questions.matchAll(/^@ (\w+)/gm)].map((m) => m[1]!)
    expect(topics.length).toBeGreaterThan(20)
    for (const m of Object.values(all)) expect([...topics, 'UNSURE', 'OFF_SUBJECT'].filter((k) => !m[`answer.${k}`])).toEqual([])
  })
})
