import { useRef, useState, type DragEvent } from 'react'
import { api, type Side, type Tx } from './api'
import { amount, date, total, words } from './format'
import { Matching } from './Matching'
import { Count, gsap, Icon, still, useGSAP } from './motion'
import type { ViewProps } from './Workspace'

export function Reconcile(props: ViewProps) {
  const { id, state, busy, act } = props
  const running = state.stage !== null && state.stage !== 'INGEST'
  const ready = state.ledger.length > 0 && state.bank.length > 0

  if (running) return <Matching stage={state.stage} />

  const count = (status: string) => state.matches.filter(m => m.status === status).length

  return (
    <>
      <div className="sources">
        <Source {...props} side="ledger" title="Internal ledger" accept=".xlsx" rows={state.ledger} file={state.ledgerFile} />
        <Source {...props} side="bank" title="Bank statement" accept=".pdf" rows={state.bank} file={state.bankFile} />
      </div>

      <section className="next" aria-live="polite">
        <p>
          {state.hasRun
            ? <><b>{count('AUTO_RECONCILED')}</b> auto-matches, <b>{count('PENDING_REVIEW')}</b> to review, <b>{state.unmatchedLedger.length}</b> unmatched in the ledger, <b>{state.unmatchedBank.length}</b> in the bank.</>
            : ready
              ? `Ready to match ${state.ledger.length} ledger entries against ${state.bank.length} bank entries.`
              : 'Load both files, then run the matching engine.'}
        </p>
        <div className="inline">
          <button className={state.hasRun ? 'secondary large' : 'primary large'} disabled={!ready || busy || state.stage !== null}
            onClick={() => {
              if (!state.hasRun || window.confirm('Run matching again? Decisions on screen will be replaced.')) {
                act(() => api.reconcile(id))
              }
            }}>
            {state.hasRun ? 'Run again' : 'Run matching'}
          </button>
          {state.hasRun && <a className="primary large" href={`#/client/${id}/review`}>Go to review<Icon name="next" /></a>}
        </div>
      </section>
    </>
  )
}

type SourceProps = ViewProps & { side: Side; title: string; accept: string; rows: Tx[]; file: string | null }

function Source({ id, state, busy, act, side, title, accept, rows, file }: SourceProps) {
  const [over, setOver] = useState(false)
  const [sending, setSending] = useState(false)
  const root = useRef<HTMLElement>(null)
  const locked = busy || state.stage !== null

  useGSAP(() => {
    if (still()) return
    if (sending) gsap.fromTo('.scanline', { y: 0 }, { y: 200, duration: 1.4, ease: 'inOut', repeat: -1, yoyo: true })
    else if (rows.length) {
      gsap.from('tbody tr:nth-child(-n+10)', { opacity: 0, y: 8, duration: 0.3, ease: 'out', stagger: 0.03, clearProps: 'all' })
    }
  }, { scope: root, dependencies: [sending, rows.length] })

  async function send(picked: File | undefined) {
    if (!picked || locked) return
    setSending(true)
    await act(() => api.upload(id, side, picked))
    setSending(false)
  }

  const drop = (e: DragEvent) => {
    e.preventDefault()
    setOver(false)
    send(e.dataTransfer.files[0])
  }

  const picker = (label: string, className: string) => (
    <label className={className + (locked ? ' disabled' : '')}>
      {label}
      <input type="file" accept={accept} disabled={locked}
        onChange={e => { send(e.target.files?.[0]); e.target.value = '' }} />
    </label>
  )

  return (
    <section ref={root} className={'sheet source' + (over ? ' over' : '')} aria-label={title}
      onDragOver={e => { e.preventDefault(); setOver(true) }}
      onDragLeave={() => setOver(false)} onDrop={drop}>
      <div className="source-head">
        <div>
          <h2>{title}</h2>
          <p className="muted">
            {sending ? 'Reading and indexing. Large files take a few minutes.'
              : rows.length ? `${file ?? 'Saved earlier'}` : `An ${accept} file`}
          </p>
        </div>
        {rows.length > 0 && !sending && picker('Replace', 'link')}
      </div>
      {sending ? (
        <div className="scanning" role="progressbar" aria-label={`Loading ${title}`}>
          {Array.from({ length: 8 }, (_, i) => <span key={i} style={{ width: `${92 - (i % 3) * 14}%` }} />)}
          <i className="scanline" />
        </div>
      ) : rows.length === 0 ? (
        <div className="dropzone">
          <Icon name="file" />
          <p>Drop the file here</p>
          {picker('Browse files', 'secondary')}
        </div>
      ) : (
        <>
          <dl className="totals">
            <div><dt>Entries</dt><dd><Count to={rows.length} /></dd></div>
            <div><dt>Debits</dt><dd>{amount(total(rows.filter(t => t.type === 'DEBIT')))}</dd></div>
            <div><dt>Credits</dt><dd>{amount(total(rows.filter(t => t.type === 'CREDIT')))}</dd></div>
          </dl>
          <div className="scroll rows">
            <table>
              <thead><tr><th>Date</th><th>Description</th><th>Type</th><th className="num">Amount</th></tr></thead>
              <tbody>
                {rows.map(t => (
                  <tr key={t.id}>
                    <td className="nowrap">{date(t.date)}</td><td>{t.narrative}</td>
                    <td>{words(t.type)}</td><td className="num">{amount(t.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  )
}
