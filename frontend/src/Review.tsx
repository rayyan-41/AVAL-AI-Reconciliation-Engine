import { api } from './api'
import { Deck } from './Deck'
import { words } from './format'
import { Unmatched } from './Unmatched'
import type { ViewProps } from './Workspace'

export function Review(props: ViewProps) {
  const { id, state, busy, act } = props
  if (!state.hasRun) {
    return <p className="empty">Nothing to review yet. <a href={`#/client/${id}/reconcile`}>Run matching first.</a></p>
  }

  return (
    <>
      <Deck {...props} />

      {state.anomalies.length > 0 && (
        <section aria-label="Anomalies">
          <div className="heading">
            <div>
              <h2>Anomalies</h2>
              <p className="muted">The report stays locked until these are acknowledged.</p>
            </div>
            <button className="secondary" disabled={busy || state.stage !== null}
              onClick={() => act(() => api.dismissAnomalies(id))}>Acknowledge all</button>
          </div>
          <ul className="sheet list">
            {state.anomalies.map((a, i) => <li key={i}><span className="tag">{words(a.category)}</span>{a.description}</li>)}
          </ul>
        </section>
      )}

      <Unmatched {...props} />
    </>
  )
}
