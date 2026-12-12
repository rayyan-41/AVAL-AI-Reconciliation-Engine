import { useEffect, useRef, useState } from 'react'
import { api, type Workspace as State } from './api'
import { Overview } from './Overview'
import { Reconcile } from './Reconcile'
import { Review } from './Review'
import { Report } from './Report'
import { gsap, Icon, still, useGSAP } from './motion'

export type ViewProps = {
  id: string
  state: State
  busy: boolean
  /** Runs a server action and shows the workspace it returns. */
  act: (action: () => Promise<State>) => Promise<boolean>
}

export function Workspace({ id, tab }: { id: string; tab: string }) {
  const [state, setState] = useState<State>()
  const [name, setName] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const root = useRef<HTMLElement>(null)
  const loaded = !!state

  useEffect(() => {
    api.workspace(id).then(setState, (e: Error) => setError(e.message))
    api.clients().then(list => setName(list.find(c => c.id === id)?.name ?? ''), () => {})
  }, [id])

  // Poll while the server is working on a background job.
  useEffect(() => {
    if (!state?.stage) return
    const timer = setTimeout(
      () => api.workspace(id).then(setState, (e: Error) => setError(e.message)), 600)
    return () => clearTimeout(timer)
  }, [id, state])

  // The red marker slides to the chosen tab, and follows it when the window resizes.
  const [width, setWidth] = useState(window.innerWidth)
  useEffect(() => {
    const measure = () => setWidth(window.innerWidth)
    window.addEventListener('resize', measure)
    return () => window.removeEventListener('resize', measure)
  }, [])
  useGSAP(() => {
    const current = root.current?.querySelector<HTMLElement>('.tabs a[aria-current]')
    if (!current) return
    gsap.to('.tab-marker', {
      x: current.offsetLeft, width: current.offsetWidth,
      duration: still() || !gsap.getProperty('.tab-marker', 'width') ? 0 : 0.3, ease: 'out',
    })
  }, { scope: root, dependencies: [tab, loaded, width, state?.matches, state?.anomalies] })

  useGSAP(() => {
    if (!loaded || still()) return
    gsap.from('.view', { opacity: 0, y: 10, duration: 0.25, ease: 'out', clearProps: 'all' })
  }, { scope: root, dependencies: [tab, loaded] })

  async function act(action: () => Promise<State>) {
    setBusy(true)
    setError('')
    try {
      setState(await action())
      return true
    } catch (e) {
      setError((e as Error).message)
      return false
    } finally {
      setBusy(false)
    }
  }

  if (!state) return <main className="page">{error ? <p className="banner error" role="alert">{error}</p> : <p className="muted">Loading…</p>}</main>

  const pending = state.matches.filter(m => m.status === 'PENDING_REVIEW').length
  const open = pending + state.unmatchedLedger.length + state.unmatchedBank.length + state.anomalies.length
  const tabs = [
    { key: 'overview', label: 'Overview' },
    { key: 'reconcile', label: 'Reconcile' },
    { key: 'review', label: 'Review', count: state.hasRun ? open : 0 },
    { key: 'report', label: 'Report' },
  ]
  const props = { id, state, busy, act }

  return (
    <main className="page" ref={root}>
      <a href="#/" className="back"><Icon name="back" />All clients</a>
      <h1 className="display">{name}</h1>
      <nav className="tabs" aria-label="Workspace">
        <span className="tab-marker" aria-hidden="true" />
        {tabs.map(t => (
          <a key={t.key} href={`#/client/${id}/${t.key}`} aria-current={tab === t.key ? 'page' : undefined}>
            {t.label}{t.count ? <span className="count">{t.count}</span> : null}
          </a>
        ))}
      </nav>
      {(error || state.error) && <p className="banner error" role="alert">{error || state.error}</p>}
      {state.notice && <p className="banner" role="status">{state.notice}</p>}
      <div className="view" key={tab}>
        {tab === 'reconcile' ? <Reconcile {...props} />
          : tab === 'review' ? <Review {...props} />
          : tab === 'report' ? <Report {...props} />
          : <Overview {...props} />}
      </div>
    </main>
  )
}
