import { useRef, useState, type FormEvent } from 'react'
import { api, type Match } from './api'
import { outcomes } from './derive'
import { amount, percent, words } from './format'
import { Count, Flip, gsap, Icon, still, useGSAP } from './motion'
import type { ViewProps } from './Workspace'

const FILTERS = [
  ['ALL', 'All'],
  ['AUTO_RECONCILED', 'Auto-reconciled'],
  ['APPROVED', 'Approved'],
  ['REJECTED', 'Rejected'],
]

const reconciled = (m: Match) => m.status === 'AUTO_RECONCILED' || m.status === 'APPROVED'

export function Report({ id, state }: ViewProps) {
  const [filter, setFilter] = useState('ALL')
  const [message, setMessage] = useState('')
  const [working, setWorking] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const before = useRef<Flip.FlipState>(null)

  // Rows slide to their new places when the filter changes.
  useGSAP(() => {
    if (before.current) Flip.from(before.current, { targets: 'tbody tr', duration: 0.3, ease: 'out',
      onEnter: rows => gsap.fromTo(rows, { opacity: 0 }, { opacity: 1, duration: 0.2 }) })
    before.current = null
  }, { scope: root, dependencies: [filter] })

  function show(key: string) {
    // Only for short lists: measuring hundreds of rows would stall the click.
    if (!still() && state.matches.length <= 80) before.current = Flip.getState(root.current!.querySelectorAll('tbody tr'))
    setFilter(key)
  }

  if (!state.hasRun) {
    return <p className="empty">No report yet. <a href={`#/client/${id}/reconcile`}>Run matching first.</a></p>
  }
  const count = (status: string) => state.matches.filter(m => m.status === status).length
  const ledger = outcomes(state.ledger.length, state.matches, 'ledger')
  const rate = ledger.total ? Math.round((ledger.done / ledger.total) * 100) : 0
  const pending = count('PENDING_REVIEW')
  const blocked = pending > 0 || state.anomalies.length > 0
  const shown = state.matches.filter(m => filter === 'ALL' || m.status === filter)

  async function send(job: () => Promise<string>) {
    setWorking(true)
    setMessage('')
    try {
      setMessage(await job())
    } catch (e) {
      setMessage((e as Error).message)
    }
    setWorking(false)
  }

  const download = () => send(async () => {
    const { name, blob } = await api.report(id)
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = name
    link.click()
    URL.revokeObjectURL(link.href)
    return `Downloaded ${name}`
  })

  function email(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const to = String(new FormData(event.currentTarget).get('to'))
    send(async () => {
      await api.email(id, to)
      return `Report sent to ${to}`
    })
  }

  return (
    <div ref={root}>
      <section className="summary">
        <p className="summary-rate"><strong><Count to={rate} suffix="%" /></strong>of the ledger reconciled</p>
        <dl>
          <div><dt>Auto-reconciled</dt><dd><Count to={count('AUTO_RECONCILED')} /></dd></div>
          <div><dt>Approved by you</dt><dd><Count to={count('APPROVED')} /></dd></div>
          <div><dt>Rejected</dt><dd><Count to={count('REJECTED')} /></dd></div>
          <div><dt>Exceptions</dt><dd><Count to={state.exceptions.length} /></dd></div>
          <div><dt>Unmatched</dt><dd><Count to={state.unmatchedLedger.length + state.unmatchedBank.length} /></dd></div>
        </dl>
      </section>

      <section className="next">
        {blocked ? (
          <>
            <p>{pending} matches and {state.anomalies.length} anomalies still need a decision before export.</p>
            <a className="primary large" href={`#/client/${id}/review`}>Finish review<Icon name="next" /></a>
          </>
        ) : (
          <>
            <button className="primary large" disabled={working} onClick={download}><Icon name="down" />Download CSV</button>
            <form className="inline" onSubmit={email}>
              <input name="to" type="email" required aria-label="Recipient email" placeholder="client@company.com" />
              <button className="secondary" disabled={working}>Email report</button>
            </form>
          </>
        )}
      </section>
      {message && <p className="banner" role="status">{message}</p>}

      <div className="heading">
        <h2>Lineage</h2>
        <div className="segmented" role="group" aria-label="Filter matches">
          {FILTERS.map(([key, label]) => (
            <button key={key} aria-pressed={filter === key} onClick={() => show(key)}>{label}</button>
          ))}
        </div>
      </div>
      {shown.length === 0 ? <p className="empty">No matches in this view.</p> : (
        <div className="sheet scroll">
          <table>
            <thead><tr><th>Ledger</th><th>Bank</th><th className="num">Amount</th><th>Method</th><th className="num">Confidence</th><th>Outcome</th></tr></thead>
            <tbody>
              {shown.map(m => (
                <tr key={m.id} data-flip-id={m.id} title={m.note ?? undefined}>
                  <td>{m.ledger.narrative}</td><td>{m.bank.narrative}</td>
                  <td className="num">{amount(m.ledger.amount)}</td><td>{words(m.type)}</td>
                  <td className="num">{percent(m.confidence)}</td>
                  <td><span className={'tag ' + m.status.toLowerCase()}>{words(m.status)}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {state.exceptions.length > 0 && (
        <>
          <h2>Exceptions</h2>
          <ul className="sheet list">
            {state.exceptions.map(e => (
              <li key={e.tx.id}>
                <span className="tag">{words(e.reason)}</span>
                {words(e.side)}: {e.tx.narrative}, {amount(e.tx.amount)}. {e.note}
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  )
}
