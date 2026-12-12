import { useEffect, useRef, useState } from 'react'
import { api, type Match, type Tx } from './api'
import { agree, parse, swipeDecision } from './derive'
import { amount, date, daysApart, percent, words } from './format'
import { Draggable, gsap, Icon, InertiaPlugin, still, useGSAP } from './motion'
import type { ViewProps } from './Workspace'

/** One suggested match at a time. Drag it, press A or R, or use the buttons. Decisions can be undone. */
export function Deck({ id, state, busy, act }: ViewProps) {
  const pending = state.matches.filter(m => m.status === 'PENDING_REVIEW')
  const decided = state.matches.filter(m => m.status === 'APPROVED' || m.status === 'REJECTED').length
  const [skipped, setSkipped] = useState(0) // position in the waiting pile
  const [flying, setFlying] = useState(false)
  const at = pending.length ? ((skipped % pending.length) + pending.length) % pending.length : 0
  const match = pending[at]
  const root = useRef<HTMLElement>(null)
  const locked = busy || flying || state.stage !== null

  async function decide(approve: boolean) {
    if (!match || locked) return
    setFlying(true)
    const card = root.current!.querySelector('.card')
    if (!still()) {
      await gsap.to(card, { x: (approve ? 1 : -1) * 520, rotation: approve ? 5 : -5, opacity: 0, duration: 0.22, ease: 'out' })
    }
    // If the server refuses, bring the card back.
    if (!await act(() => api.review(id, [match.id], approve))) gsap.set(card, { x: 0, rotation: 0, opacity: 1 })
    setFlying(false)
  }

  const undo = () => {
    if (state.canUndo && !locked) act(() => api.undo(id))
  }

  // The listeners below are attached once per card, so they call through a ref.
  const latest = useRef(decide)
  latest.current = decide
  const latestUndo = useRef(undo)
  latestUndo.current = undo

  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      if (e.repeat || e.ctrlKey || e.metaKey || e.altKey || (e.target as Element).closest('input, select, textarea')) return
      const letter = e.key.toLowerCase()
      if (letter === 'a') latest.current(true)
      else if (letter === 'r') latest.current(false)
      else if (letter === 's') setSkipped(n => n + 1)
      else if (letter === 'b') setSkipped(n => n - 1)
      else if (letter === 'u') latestUndo.current()
    }
    window.addEventListener('keydown', key)
    return () => window.removeEventListener('keydown', key)
  }, [])

  useGSAP(() => {
    const card = root.current?.querySelector<HTMLElement>('.card')
    if (!card) return
    if (!still()) {
      gsap.from(card, { opacity: 0, scale: 0.96, y: 14, duration: 0.25, ease: 'out' })
      gsap.from('.tie .line', { scaleX: 0, duration: 0.5, ease: 'inOut', delay: 0.05 })
    }
    InertiaPlugin.track(card, 'x')
    const stamp = (x: number) => {
      gsap.set(card.querySelector('.stamp.yes'), { opacity: gsap.utils.clamp(0, 1, x / 160) })
      gsap.set(card.querySelector('.stamp.no'), { opacity: gsap.utils.clamp(0, 1, -x / 160) })
    }
    const [drag] = Draggable.create(card, {
      type: 'x',
      onDrag() {
        gsap.set(card, { rotation: this.x / 60 })
        stamp(this.x)
      },
      onRelease() {
        const choice = swipeDecision(this.x, InertiaPlugin.getVelocity(card, 'x'), card.offsetWidth)
        if (choice) latest.current(choice === 'approve')
        else {
          gsap.to(card, { x: 0, rotation: 0, duration: 0.35, ease: 'out' })
          stamp(0)
        }
      },
    })
    return () => {
      drag.kill()
      InertiaPlugin.untrack(card)
    }
  }, { scope: root, dependencies: [match?.id] })

  const all = (approve: boolean) => {
    if (window.confirm(`${approve ? 'Approve' : 'Reject'} all ${pending.length} pending matches?`)) {
      act(() => api.review(id, pending.map(m => m.id), approve))
    }
  }

  return (
    <section ref={root} aria-label="Suggested matches">
      <div className="heading">
        <div>
          <h2>Suggested matches</h2>
          <p className="muted" role="status">{pending.length} waiting, {decided} decided</p>
        </div>
        {pending.length > 1 && (
          <div className="inline">
            <button className="link" disabled={locked} onClick={() => all(false)}>Reject all</button>
            <button className="link" disabled={locked} onClick={() => all(true)}>Approve all</button>
          </div>
        )}
      </div>
      {pending.length + decided > 0 && (
        <div className="progress" aria-hidden="true">
          <span style={{ transform: `scaleX(${decided / (pending.length + decided)})` }} />
        </div>
      )}

      {!match ? <p className="empty">No matches are waiting for a decision.</p> : (
        <>
          <div className="deck">
            <Card key={match.id} match={match} />
          </div>
          <div className="decide">
            <button className="secondary large" disabled={locked} onClick={() => decide(false)}>
              <Icon name="cross" />Reject<kbd>R</kbd>
            </button>
            <button className="primary large" disabled={locked} onClick={() => decide(true)}>
              <Icon name="check" />Approve<kbd>A</kbd>
            </button>
          </div>
        </>
      )}
      <div className="steps">
        {pending.length > 1 && (
          <>
            <button className="link" disabled={locked} onClick={() => setSkipped(n => n - 1)}>
              <Icon name="back" />Previous<kbd>B</kbd>
            </button>
            <span className="muted">{at + 1} of {pending.length}</span>
            <button className="link" disabled={locked} onClick={() => setSkipped(n => n + 1)}>
              Skip<Icon name="next" /><kbd>S</kbd>
            </button>
          </>
        )}
        {state.canUndo && (
          <button className="secondary" disabled={locked} onClick={undo}>Undo last decision<kbd>U</kbd></button>
        )}
      </div>
    </section>
  )
}

function Entry({ side, tx }: { side: string; tx: Tx }) {
  const { title, party, reference, account } = parse(tx.narrative)
  const fields = [['Counterparty', party], ['Reference', reference], ['Account', account]].filter(([, value]) => value)
  return (
    <div className="entry">
      <h3>{side}</h3>
      <p className="money">{amount(tx.amount)}</p>
      <p className="muted">{words(tx.type)}, {date(tx.date)}</p>
      <p className="title">{title}</p>
      <dl>
        {fields.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
      </dl>
      <details>
        <summary>Original text</summary>
        <p>{tx.narrative}</p>
      </details>
    </div>
  )
}

function Check({ label, same, detail }: { label: string; same: boolean; detail?: string }) {
  return (
    <li className={same ? 'agrees' : 'differs'}>
      <Icon name={same ? 'check' : 'cross'} />{detail ?? `${same ? 'Same' : 'Different'} ${label}`}
    </li>
  )
}

function Card({ match }: { match: Match }) {
  const difference = Math.abs(Math.abs(match.ledger.amount) - Math.abs(match.bank.amount))
  const days = daysApart(match.ledger.date, match.bank.date)
  const [ledger, bank] = [parse(match.ledger.narrative), parse(match.bank.narrative)]
  const party = agree(ledger.party, bank.party)
  const reference = agree(ledger.reference, bank.reference)
  return (
    <article className="card">
      <span className="stamp yes" aria-hidden="true">Approve</span>
      <span className="stamp no" aria-hidden="true">Reject</span>
      <Entry side="Ledger" tx={match.ledger} />
      <div className="tie">
        <span className="line" aria-hidden="true" />
        <p className="confidence">
          <strong>{percent(match.confidence)}</strong>
          {match.type === 'AI_PROBABILISTIC' ? 'matched by meaning' : 'matched by rule'}
        </p>
        <ul className="checks">
          <Check label="amount" same={!difference} detail={difference ? `Differs by ${amount(difference)}` : undefined} />
          <Check label="date" same={!days} detail={days ? `${days} day${days > 1 ? 's' : ''} apart` : undefined} />
          {party !== null && <Check label="counterparty" same={party} />}
          {reference !== null && <Check label="reference" same={reference} />}
        </ul>
      </div>
      <Entry side="Bank" tx={match.bank} />
      {match.note && <p className="why">{match.note}</p>}
    </article>
  )
}
