import { useEffect, useState } from 'react'
import { api, type HistoryRow } from './api'
import { Flow } from './Flow'
import { date, percent, words } from './format'
import { Icon } from './motion'
import type { ViewProps } from './Workspace'

export function Overview({ id, state }: ViewProps) {
  const [history, setHistory] = useState<HistoryRow[]>([])
  useEffect(() => {
    api.history(id).then(setHistory, () => {})
  }, [id])

  const { policy, matches, hasRun, anomalies } = state
  const pending = matches.filter(m => m.status === 'PENDING_REVIEW').length

  const next = !state.ledger.length || !state.bank.length
    ? { text: 'Load the ledger and the bank statement to begin.', tab: 'reconcile', label: 'Load files' }
    : !hasRun
      ? { text: 'Both files are loaded and ready to match.', tab: 'reconcile', label: 'Run matching' }
      : pending || anomalies.length
        ? { text: `${pending} matches and ${anomalies.length} anomalies need a decision.`, tab: 'review', label: 'Start review' }
        : { text: 'Everything is decided. The report is ready.', tab: 'report', label: 'Get the report' }

  const floor = policy.reviewFloor * 100
  const auto = policy.autoConfirm * 100

  return (
    <>
      <Flow state={state} />
      <section className="next">
        <p>{next.text}</p>
        <a className="primary large" href={`#/client/${id}/${next.tab}`}>{next.label}<Icon name="next" /></a>
      </section>

      <h2>How matches are judged</h2>
      <div className="scale" role="img"
        aria-label={`Rejected below ${percent(policy.reviewFloor)}, reviewed up to ${percent(policy.autoConfirm)}, confirmed above.`}>
        <span className="reject" style={{ width: `${floor}%` }}>Rejected</span>
        <span className="review" style={{ width: `${auto - floor}%` }}>You decide</span>
        <span className="confirm" style={{ width: `${100 - auto}%` }}>Auto</span>
      </div>
      <div className="ticks" aria-hidden="true">
        <span style={{ left: `${floor}%` }}>{percent(policy.reviewFloor)}</span>
        <span style={{ left: `${auto}%` }}>{percent(policy.autoConfirm)}</span>
      </div>
      <p className="muted">
        Dates may differ by {policy.dateToleranceDays} days. The AI looks at the {policy.candidates} closest bank entries.
        Equally good candidates always come to you.
      </p>

      <h2>History</h2>
      {history.length === 0 ? <p className="empty">No reconciliations recorded yet.</p> : (
        <div className="sheet scroll">
          <table>
            <thead><tr><th>Date</th><th>Matches</th><th>Reconciled</th><th>Rate</th><th>Not reconciled</th><th>Status</th></tr></thead>
            <tbody>
              {history.map((r, i) => (
                <tr key={i}>
                  <td>{date(r.date)}</td><td>{r.transactions}</td><td>{r.matched}</td>
                  <td>{r.rate}</td><td>{r.unmatched}</td><td>{words(r.status)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
