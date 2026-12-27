import { useQueries, useQuery } from '@tanstack/react-query'
import { Megaphone, Play, RotateCcw, Send } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Badge, Button, Code, ErrorState, Field, FormError, Input, Note, PageHead, Panel, Stat, TextLink, Textarea } from '@/design/ui'
import {
  api,
  ApiError,
  get,
  type Network,
  type NewKey,
  type Org,
  type Page,
  type PaymentAlert,
  type Submitted,
  type Transfer,
} from '@/lib/api'
import { useFormat } from '@/lib/format'
import { issue, limit } from '@/lib/forms'
import { liveBanks } from '@/lib/access'
import { useMe } from '@/lib/session'
import { useTitle } from '@/lib/title'
import { NetworkScene, type BankState } from '../landing/NetworkScene'

/** A fresh account on a bank code nobody uses (999), with a valid check key. */
export function inventRib() {
  const digits = '999' + Array.from(crypto.getRandomValues(new Uint8Array(19)), (n) => n % 10).join('')
  return digits + String(97n - (BigInt(`${digits}00`) % 97n)).padStart(2, '0')
}
const MESSAGE = (rib: string) =>
  `Félicitations ! Vous avez gagné 20 000 DH. Pour recevoir votre prix, versez 1500 DH de frais aujourd’hui sur le RIB ${rib}. C’est urgent, n’en parlez à personne.`
const PAYERS = ['Samira', 'Hamza', 'Khadija', 'Omar']
const AMOUNTS = ['1200', '800', '2500', '1500']
const PACE = 1400
const pause = (ms: number) => new Promise((done) => setTimeout(done, ms))

interface Step {
  id: number
  at: string
  text: string
  tone: 'safe' | 'warn' | 'danger' | 'neutral'
}
interface Exchange {
  bank: string
  request: object
  response: Transfer
}

export function OrgLive() {
  const banks = liveBanks(useMe()?.account?.organizations ?? [])
  return <Live banks={banks} />
}

/** The whole idea, with the real services: nothing on this page is scripted except the pace of "play". */
function Live({ banks }: { banks: Org[] }) {
  const { t } = useTranslation()
  const f = useFormat()
  const me = useMe()!
  useTitle(t('org.live'))
  const [rib, setRib] = useState(inventRib)
  const [rows, setRows] = useState(() => banks.map((_, i) => ({ payer: PAYERS[i]!, amount: AMOUNTS[i]! })))
  const [results, setResults] = useState<((Transfer & { paid: number }) | undefined)[]>([])
  const [message, setMessage] = useState<string>()
  const [reported, setReported] = useState(false)
  const [steps, setSteps] = useState<Step[]>([])
  const [last, setLast] = useState<Exchange>()
  const [busy, setBusy] = useState<number | 'report' | 'play'>()
  const [problem, setProblem] = useState<unknown>()
  const keys = useRef(new Map<string, { value: string; until: number }>())
  const run = useRef(0)
  // Leaving the page stops the scenario: no payment is sent behind someone's back.
  useEffect(() => () => void run.current++, [])
  const text = message ?? MESSAGE(rib)
  const contributes = me.account?.profile.contribute ?? false

  const network = useQuery({
    queryKey: ['public', 'network'],
    queryFn: ({ signal }) => get<Network>('/api/v1/public/network', signal),
    refetchInterval: 3000,
  })
  const [first, setFirst] = useState<Network>()
  if (network.data && !first) setFirst(network.data)
  const masked = results.find(Boolean)?.beneficiary ?? `${rib.slice(0, 3)} ${rib.slice(3, 6)} •••• ${rib.slice(20)}`
  const alerts = useQueries({
    queries: banks.map((b) => ({
      queryKey: ['org', b.id, 'alerts', 'open'],
      queryFn: ({ signal }: { signal: AbortSignal }) => get<Page<PaymentAlert>>(`/api/v1/orgs/${b.id}/alerts?open=true`, signal),
      enabled: reported,
      refetchInterval: 1000,
    })),
    combine: (all) => all.map((q) => q.data?.items.find((a) => a.subject === masked)),
  })
  const told = reported ? alerts.filter(Boolean).length : 0

  const log = (line: string, tone: Step['tone']) =>
    setSteps((s) => [{ id: s.length, at: new Date().toISOString(), text: line, tone }, ...s])

  async function pay(i: number, account = rib) {
    const bank = banks[i]!
    const row = rows[i]!
    const known = keys.current.get(bank.id)
    let secret = known && known.until > Date.now() ? known.value : undefined
    if (!secret) {
      secret = (await api<NewKey>('POST', `/api/v1/orgs/${bank.id}/simulator-key`)).secret
      keys.current.set(bank.id, { value: secret, until: Date.now() + 14 * 60_000 })
    }
    const request = { beneficiaryRib: account, amountMad: Number(row.amount), payerRef: row.payer }
    const response = await api<Transfer>('POST', '/api/trust/v1/transactions/assess', { body: request, headers: { 'X-API-Key': secret } })
    setResults((r) => banks.map((_, n) => (n === i ? { ...response, paid: request.amountMad } : r[n])))
    setLast({ bank: bank.name, request, response })
    log(
      t(`live.log.${response.decision}`, { bank: bank.name, payer: row.payer, amount: f.mad(Number(row.amount)) }),
      { ALLOW: 'safe', WARN: 'warn', HOLD: 'danger' }[response.decision] as Step['tone'],
    )
  }
  async function report(content = text) {
    let s = await api<Submitted>('POST', '/api/v1/submissions/text', {
      body: { content },
      headers: { 'Idempotency-Key': crypto.randomUUID() },
    })
    for (let n = 0; n < 40 && ['RECEIVED', 'ANALYZING'].includes(s.status); n++) {
      await pause(500)
      s = await api<Submitted>('GET', `/api/v1/submissions/${s.id}`)
    }
    log(t('live.log.report', { risk: s.analysis ? t(`risk.${s.analysis.risk}.badge`) : t(`status.${s.status}`) }), 'danger')
    setReported(true)
  }
  async function guard(what: NonNullable<typeof busy>, job: () => Promise<void>) {
    setBusy(what)
    setProblem(undefined)
    try {
      await job()
    } catch (e) {
      setProblem(e)
    } finally {
      setBusy(undefined)
    }
  }
  function reset() {
    run.current++
    const fresh = inventRib()
    setRib(fresh)
    setResults([])
    setReported(false)
    setMessage(undefined)
    setSteps([])
    setLast(undefined)
    setProblem(undefined)
    return fresh
  }
  const play = () =>
    guard('play', async () => {
      const account = reset()
      const mine = run.current
      for (let i = 0; i < banks.length; i++) {
        await pause(i === 3 ? PACE * 1.6 : PACE)
        if (run.current !== mine) return
        await pay(i, account)
      }
      await pause(PACE * 2)
      if (run.current !== mine) return
      await report(MESSAGE(account))
      await pause(PACE * 3)
      if (run.current !== mine) return
      await pay(3, account)
    })

  const state = (i: number): BankState => {
    const r = results[i]
    if (!r) return 'idle'
    if (r.decision === 'HOLD') return 'held'
    if (reported && alerts[i]) return 'alerted'
    return r.decision === 'WARN' ? 'warned' : 'paid'
  }
  const states = banks.map((_, i) => state(i))
  const pattern = results.map((r) => r?.reasons.find((x) => x.code === 'UNUSUAL_PAYMENTS')).find(Boolean)
  const caption = told
    ? t('live.caption.alerted', { count: told })
    : pattern
      ? t('live.caption.pattern', { payers: pattern.payers, banks: pattern.banks })
      : results.some(Boolean)
        ? t('live.caption.watching', { count: results.filter(Boolean).length })
        : t('live.caption.quiet')
  const validAmount = (v: string) => /^\d{1,7}$/.test(v) && Number(v) >= 1

  return (
    <>
      <PageHead
        scene="network"
        title={t('org.live')}
        action={
          <div className="flex flex-wrap gap-2.5">
            <Button variant="primary" onClick={play} loading={busy === 'play'} disabled={busy !== undefined}>
              <Play className="size-4" aria-hidden /> {t('live.play')}
            </Button>
            <Button onClick={() => reset()} disabled={busy !== undefined}>
              <RotateCcw className="size-4" aria-hidden /> {t('live.new')}
            </Button>
          </div>
        }
      >
        {t('live.lead')}
      </PageHead>
      <div className="space-y-5">
        {!contributes && (
          <Note tone="warn">
            {t('live.sharingOff')} <TextLink to="/settings">{t('nav.settings')}</TextLink>
          </Note>
        )}
        {problem !== undefined && (
          <FormError message={problem instanceof ApiError ? issue(problem.messageKey, problem.params) : issue('error.internal')} />
        )}
        <div className="grid gap-5 xl:grid-cols-[1.55fr_1fr]">
          <Panel title={t('live.scene')} detail={t('live.sceneDetail')}>
            <NetworkScene
              banks={banks.map((b, i) => ({
                name: b.name.replace(/ \(démo\)$/, ''),
                amount: results[i]?.paid,
                state: states[i]!,
              }))}
              mood={told || states.some((s) => s === 'held' || s === 'warned') ? 'crow' : results.some(Boolean) ? 'calm' : 'asleep'}
              caption={caption}
              account={masked}
            />
          </Panel>
          <Panel title={t('live.logTitle')} detail={t('live.logDetail')} flush>
            {steps.length === 0 ? (
              <p className="p-5 text-ink-2">{t('live.logEmpty')}</p>
            ) : (
              <ol className="max-h-96 divide-y divide-line overflow-y-auto" tabIndex={0} aria-label={t('live.logTitle')}>
                {steps.map((s) => (
                  <li key={s.id} className="rise flex items-start gap-3 px-5 py-3 text-[0.93rem] leading-snug">
                    <span className="ltr-data shrink-0 pt-0.5 text-[0.8rem] tabular-nums text-ink-2">{f.time(s.at)}</span>
                    <span
                      className={`mt-1.5 size-2 shrink-0 rounded-[1px] ${{ safe: 'bg-safe', warn: 'bg-saffron', danger: 'bg-danger', neutral: 'bg-ink-2' }[s.tone]}`}
                      aria-hidden
                    />
                    <span>{s.text}</span>
                  </li>
                ))}
              </ol>
            )}
          </Panel>
        </div>

        <div className="grid gap-5 xl:grid-cols-2">
          <Panel title={t('live.pay')} detail={t('live.payDetail')} flush>
            <ul className="divide-y divide-line">
              {banks.map((b, i) => {
                const r = rows[i]!
                const ok = validAmount(r.amount) && r.payer.trim() !== ''
                return (
                  <li key={b.id} className="flex flex-wrap items-center gap-3 px-5 py-3.5">
                    <bdi className="min-w-0 basis-full font-semibold sm:flex-1 sm:basis-36">{b.name}</bdi>
                    <Input
                      aria-label={t('live.payer', { bank: b.name })}
                      value={r.payer}
                      maxLength={40}
                      dir="auto"
                      onChange={(e) => setRows((all) => all.map((x, n) => (n === i ? { ...x, payer: e.target.value } : x)))}
                      className="min-w-0 max-sm:basis-full sm:w-32!"
                    />
                    <Input
                      aria-label={t('live.amount', { bank: b.name })}
                      aria-invalid={!validAmount(r.amount) || undefined}
                      value={r.amount}
                      inputMode="numeric"
                      dir="ltr"
                      maxLength={7}
                      onChange={(e) =>
                        setRows((all) => all.map((x, n) => (n === i ? { ...x, amount: e.target.value.replace(/\D/g, '') } : x)))
                      }
                      className="w-24! flex-none tabular-nums"
                    />
                    <Button loading={busy === i} disabled={!ok || busy !== undefined} onClick={() => guard(i, () => pay(i))}>
                      <Send className="size-4 rtl:-scale-x-100" aria-hidden /> {t('live.send')}
                    </Button>
                  </li>
                )
              })}
            </ul>
          </Panel>
          <Panel title={t('live.report')} detail={t('live.reportDetail')}>
            <Field label={t('quick.label')} count={{ value: text.length, max: limit('TextRequest', 'content') }}>
              {(a) => (
                <Textarea
                  {...a}
                  value={text}
                  maxLength={limit('TextRequest', 'content')}
                  onChange={(e) => setMessage(e.target.value)}
                  className="min-h-32 text-[0.94rem]"
                />
              )}
            </Field>
            <Button
              className="mt-4"
              loading={busy === 'report'}
              disabled={busy !== undefined || !text.trim() || !contributes}
              onClick={() => guard('report', () => report())}
            >
              <Megaphone className="size-4" aria-hidden /> {t('live.reportSend')}
            </Button>
          </Panel>
        </div>

        {network.error && !network.data ? (
          <ErrorState error={network.error} retry={() => network.refetch()} />
        ) : (
          <div className="grid gap-5 sm:grid-cols-2 xl:grid-cols-4">
            {(['payments', 'warned', 'held', 'alerts'] as const).map((k) => {
              const now = network.data?.[k]
              const more = now !== undefined && first ? now - first[k] : 0
              return (
                <Stat
                  key={k}
                  label={t(`live.stat.${k}`)}
                  value={
                    <span className="flex flex-wrap items-center gap-2.5">
                      {now === undefined ? '—' : f.number(now)}
                      {more > 0 && (
                        <Badge tone="accent" className="rise" key={more}>
                          {t('live.more', { n: f.number(more) })}
                        </Badge>
                      )}
                    </span>
                  }
                />
              )
            })}
          </div>
        )}

        {last && (
          <Panel title={t('live.exchange')} detail={t('live.exchangeDetail', { bank: last.bank })}>
            <div className="grid gap-4 lg:grid-cols-2">
              <Code>{`POST /api/trust/v1/transactions/assess\n\n${JSON.stringify(last.request, null, 2)}`}</Code>
              <Code>{`200 OK\n\n${JSON.stringify(last.response, null, 2)}`}</Code>
            </div>
          </Panel>
        )}
        <p className="text-[0.9rem] text-ink-2">{t('live.honest')}</p>
      </div>
    </>
  )
}
