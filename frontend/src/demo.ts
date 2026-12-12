// The public demo: a recorded run of the retail sample, played back in the browser.
// No server, database or AI is involved, and nothing a visitor does leaves their tab.
import type { Match, Side, Tx, User, Workspace } from './api'

export const SAMPLE_FILES: Record<Side, string> = {
  ledger: 'company_ledger_brightline.xlsx',
  bank: 'bank_statement_pacific_trust.pdf',
}
const CLIENT = { id: 'brightline', name: 'Brightline Retail' }
const USER: User = { fullName: 'Demo Visitor', username: 'demo', role: 'ACCOUNTANT', location: 'DHA V' }
const KEY = 'aire-demo'

const wait = (ms: number) => new Promise(done => setTimeout(done, ms))
let recording: Promise<Workspace> | undefined
const recorded = () => (recording ??= import('./demo-data.ts')
  .then(file => file.default as Workspace))

const nothingRun = {
  hasRun: false, canUndo: false, matches: [], unmatchedLedger: [], unmatchedBank: [], anomalies: [], exceptions: [],
}
let state: Workspace | undefined
let decisions: Match[][] = [] // the matches as they stood before each review action

async function current() {
  if (!state) {
    const { policy } = await recorded()
    state = { ...nothingRun, stage: null, error: null, ledger: [], bank: [], ledgerFile: null, bankFile: null, policy }
  }
  return state
}

/** Applies a change and recomputes what is still unmatched, as the server does. */
async function change(patch: Partial<Workspace>) {
  const next = { ...await current(), notice: undefined, ...patch }
  const claimed = new Set([
    ...next.matches.filter(m => m.status !== 'REJECTED').flatMap(m => [m.ledger.id, m.bank.id]),
    ...next.exceptions.map(e => e.tx.id),
  ])
  const free = (rows: Tx[]) => (next.hasRun ? rows.filter(t => !claimed.has(t.id)) : [])
  state = { ...next, unmatchedLedger: free(next.ledger), unmatchedBank: free(next.bank) }
  return state
}

const manual = (ledger: Tx, bank: Tx, note: string): Match => ({
  id: `manual-${ledger.id}-${bank.id}`, ledger, bank, note, confidence: 1, type: 'FORCE_OVERRIDE', status: 'APPROVED',
})
const pick = (rows: Tx[], ids: string[]) => rows.filter(t => ids.includes(t.id))
const sum = (rows: Tx[]) => rows.reduce((total, t) => total + Math.abs(t.amount), 0)

export const api = {
  session: async () => ({ user: globalThis.sessionStorage?.getItem(KEY) ? USER : null }),
  login: async () => {
    globalThis.sessionStorage?.setItem(KEY, '1')
    return { user: USER }
  },
  logout: async () => {
    globalThis.sessionStorage?.removeItem(KEY)
    state = undefined
    decisions = []
  },
  clients: async () => [CLIENT],
  addClient: async (_name: string): Promise<typeof CLIENT> => {
    throw new Error('The demo has one sample client. Adding clients is switched off here.')
  },

  // A fresh object each time, like a server reply: the screen only keeps polling when it changes.
  workspace: async (_client: string) => ({ ...await current() }),
  history: async (_client: string) => {
    const { hasRun, matches, ledger } = await current()
    if (!hasRun) return []
    const done = matches.filter(m => m.status === 'AUTO_RECONCILED' || m.status === 'APPROVED').length
    return [{
      date: '2026-12-12', transactions: String(ledger.length), matched: String(done),
      rate: `${((done / ledger.length) * 100).toFixed(1)}%`, unmatched: String(ledger.length - done), status: 'OPEN',
    }]
  },
  upload: async (_client: string, side: Side, _file?: File) => {
    const source = await recorded()
    await wait(1800)
    decisions = []
    return change({ ...nothingRun, [side]: source[side], [`${side}File`]: SAMPLE_FILES[side] })
  },
  reconcile: async (_client: string) => {
    const source = await recorded()
    decisions = []
    const started = await change({ ...nothingRun, stage: 'PREPARE' })
    // The screen polls `workspace` while a stage is set.
    void (async () => {
      for (const stage of ['RULE_MATCH', 'SEMANTIC_MATCH', 'CLASSIFY', 'PERSIST']) {
        await wait(900)
        await change({ stage })
      }
      await wait(700)
      await change({ stage: null, hasRun: true, matches: source.matches, anomalies: source.anomalies })
    })()
    return started
  },
  review: async (_client: string, ids: string[], approve: boolean) => {
    const before = (await current()).matches
    let matches = before
    for (const id of ids) {
      const chosen = matches.find(m => m.id === id && m.status === 'PENDING_REVIEW')
      if (!chosen) continue
      matches = matches.map((m): Match => {
        if (m === chosen) return { ...m, status: approve ? 'APPROVED' : 'REJECTED' }
        const clashes = m.ledger.id === chosen.ledger.id || m.bank.id === chosen.bank.id
        return approve && clashes && m.status === 'PENDING_REVIEW' ? { ...m, status: 'REJECTED' } : m
      })
    }
    if (matches !== before) decisions.push(before)
    return change({ matches, canUndo: decisions.length > 0 })
  },
  undo: async (_client: string) => {
    const before = decisions.pop()
    if (!before) throw new Error('There is nothing to undo.')
    // Only review decisions are reverted; manual links made since stay.
    const manualLinks = (await current()).matches.filter(m => !before.some(b => b.id === m.id))
    return change({ matches: [...before, ...manualLinks], canUndo: decisions.length > 0 })
  },
  link: async (_client: string, ledgerId: string, bankId: string, note: string) => {
    const s = await current()
    return change({ matches: [...s.matches, manual(pick(s.ledger, [ledgerId])[0], pick(s.bank, [bankId])[0], note)] })
  },
  consolidate: async (_client: string, ledgerIds: string[], bankIds: string[], tolerancePct: number) => {
    const s = await current()
    const ledger = pick(s.ledger, ledgerIds)
    const bank = pick(s.bank, bankIds)
    if (Math.abs(sum(ledger) - sum(bank)) > sum(ledger) * (tolerancePct / 100)) {
      return change({ notice: 'The sums differ by more than the tolerance, so nothing was consolidated.' })
    }
    const made = Array.from({ length: Math.max(ledger.length, bank.length) }, (_, i) =>
      manual(ledger[i % ledger.length], bank[i % bank.length], 'Consolidated'))
    return change({ matches: [...s.matches, ...made] })
  },
  unresolvable: async (_client: string, ledgerIds: string[], bankIds: string[], reason: string, note: string) => {
    const s = await current()
    const add = (rows: Tx[], side: 'LEDGER' | 'BANK') => rows.map(tx => ({ tx, side, reason, note }))
    return change({ exceptions: [...s.exceptions,
      ...add(pick(s.ledger, ledgerIds), 'LEDGER'), ...add(pick(s.bank, bankIds), 'BANK')] })
  },
  dismissAnomalies: async (_client: string) => change({ anomalies: [] }),
  report: async (_client: string) => {
    const s = await current()
    const cell = (value: string | number) => `"${String(value).replaceAll('"', '""')}"`
    const rows = [
      ['Section', 'Ledger', 'Bank', 'Amount', 'Status'],
      ...s.matches.map(m => ['MATCH', m.ledger.narrative, m.bank.narrative, m.ledger.amount, m.status]),
      ...s.unmatchedLedger.map(t => ['UNMATCHED_LEDGER', t.narrative, '', t.amount, '']),
      ...s.unmatchedBank.map(t => ['UNMATCHED_BANK', '', t.narrative, t.amount, '']),
      ...s.exceptions.map(e => ['EXCEPTION', e.tx.narrative, '', e.tx.amount, e.reason]),
    ]
    const csv = rows.map(row => row.map(cell).join(',')).join('\n')
    return { name: 'demo_reconciliation_report.csv', blob: new Blob([csv], { type: 'text/csv' }) }
  },
  email: async (_client: string, _to: string): Promise<void> => {
    throw new Error('Email is switched off in the demo.')
  },
}
