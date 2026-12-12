import { useRef, useState } from 'react'
import { api, type Tx } from './api'
import { parse } from './derive'
import { amount, date, total, words } from './format'
import { gsap, still, useGSAP } from './motion'
import type { ViewProps } from './Workspace'

const REASONS = ['BANK_CHARGE', 'TIMING_DIFFERENCE', 'LEDGER_ERROR', 'PENDING_INVESTIGATION', 'APPROVED_WRITE_OFF']

export function Unmatched({ id, state, busy, act }: ViewProps) {
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [note, setNote] = useState('')
  const [reason, setReason] = useState('')
  const [tolerance, setTolerance] = useState('2')
  const root = useRef<HTMLElement>(null)

  const ledger = state.unmatchedLedger.filter(t => picked.has(t.id))
  const bank = state.unmatchedBank.filter(t => picked.has(t.id))
  const count = ledger.length + bank.length
  const locked = busy || state.stage !== null
  const canLink = ledger.length === 1 && bank.length === 1
  const canConsolidate = ledger.length > 0 && bank.length > 0 && count >= 3
  const gap = Math.abs(total(ledger) - total(bank))

  useGSAP(() => {
    if (count && !still()) gsap.from('.dock', { y: 40, opacity: 0, duration: 0.3, ease: 'out', clearProps: 'all' })
  }, { scope: root, dependencies: [count > 0] })

  const toggle = (txId: string) => setPicked(previous => {
    const next = new Set(previous)
    if (!next.delete(txId)) next.add(txId)
    return next
  })

  async function run(action: Parameters<typeof act>[0]) {
    if (await act(action)) {
      setPicked(new Set())
      setNote('')
      setReason('')
    }
  }

  const column = (title: string, rows: Tx[]) => (
    <section className="column" aria-label={title}>
      <h3>{title} <span className="muted">({rows.length})</span></h3>
      {rows.length === 0 ? <p className="empty">All accounted for.</p> : (
        <ul className="sheet">
          {rows.map(t => (
            <li key={t.id}>
              <label>
                <input type="checkbox" checked={picked.has(t.id)} onChange={() => toggle(t.id)} />
                <span title={t.narrative}>
                  {parse(t.narrative).title}
                  <small>{[parse(t.narrative).party, parse(t.narrative).reference, date(t.date), words(t.type)].filter(Boolean).join(', ')}</small>
                </span>
                <b>{amount(t.amount)}</b>
              </label>
            </li>
          ))}
        </ul>
      )}
    </section>
  )

  return (
    <section ref={root} aria-label="Unmatched entries">
      <div className="heading">
        <div>
          <h2>Unmatched entries</h2>
          <p className="muted">
            Tick one from each side to link them, several to consolidate, or any to record an exception.
            Whatever stays here is listed as unmatched in the report.
          </p>
        </div>
      </div>
      <div className="columns">
        {column('In the ledger, not the bank', state.unmatchedLedger)}
        {column('In the bank, not the ledger', state.unmatchedBank)}
      </div>

      {count > 0 && (
        <div className="dock" role="region" aria-label="Actions for selected entries">
          <p className="balance">
            <span>Ledger<b>{amount(total(ledger))}</b></span>
            <span className={ledger.length && bank.length && gap < 0.005 ? 'agrees' : 'differs'}>
              Difference<b>{amount(gap)}</b>
            </span>
            <span>Bank<b>{amount(total(bank))}</b></span>
          </p>
          <div className="inline">
            <input aria-label="Note" placeholder="Note (required to link or except)" value={note} maxLength={1000}
              onChange={e => setNote(e.target.value)} />
            {canLink && (
              <button className="primary" disabled={locked || !note.trim()}
                onClick={() => run(() => api.link(id, ledger[0].id, bank[0].id, note))}>Link pair</button>
            )}
            {canConsolidate && (
              <>
                <label className="tolerance">Tolerance %
                  <input type="number" min="0" max="100" step="0.5" value={tolerance}
                    onChange={e => setTolerance(e.target.value)} />
                </label>
                <button className="primary" disabled={locked || tolerance === ''}
                  onClick={() => run(() => api.consolidate(id, ledger.map(t => t.id), bank.map(t => t.id), Number(tolerance)))}>
                  Consolidate
                </button>
              </>
            )}
            <select aria-label="Exception reason" value={reason} onChange={e => setReason(e.target.value)}>
              <option value="">Exception reason…</option>
              {REASONS.map(r => <option key={r} value={r}>{words(r)}</option>)}
            </select>
            <button className="secondary" disabled={locked || !note.trim() || !reason}
              onClick={() => run(() => api.unresolvable(id, ledger.map(t => t.id), bank.map(t => t.id), reason, note))}>
              Record exception
            </button>
          </div>
        </div>
      )}
    </section>
  )
}
