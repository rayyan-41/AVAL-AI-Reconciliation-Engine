import { useRef } from 'react'
import { outcomes } from './derive'
import { Count, gsap, still, useGSAP } from './motion'
import type { Workspace } from './api'

const H = 260
const CENTRE = [100, 160] // where both sides meet

function Side({ title, parts }: { title: string; parts: ReturnType<typeof outcomes> }) {
  return (
    <dl className="flow-side">
      <dt>{title}</dt>
      <dd className="flow-total"><Count to={parts.total} /></dd>
      <dd><i className="key done" />{parts.done} reconciled</dd>
      <dd><i className="key waiting" />{parts.waiting} to review</dd>
      <dd><i className="key open" />{parts.open} unresolved</dd>
    </dl>
  )
}

/** The ledger and the bank flowing into what has been reconciled. */
export function Flow({ state }: { state: Workspace }) {
  const root = useRef<HTMLElement>(null)
  const ledger = outcomes(state.ledger.length, state.matches, 'ledger')
  const bank = outcomes(state.bank.length, state.matches, 'bank')
  const most = Math.max(ledger.total, bank.total) || 1
  const rate = ledger.total ? Math.round((ledger.done / ledger.total) * 100) : 0

  useGSAP(() => {
    if (still()) return
    const reveal = { scaleX: 0, duration: 0.8, ease: 'inOut' }
    gsap.from('.from-left', { ...reveal, svgOrigin: '0 0' })
    gsap.from('.from-right', { ...reveal, svgOrigin: '1000 0' })
    gsap.from('.flow-rate', { opacity: 0, scale: 0.95, duration: 0.4, delay: 0.6, ease: 'out' })
  }, { scope: root })

  const side = (parts: typeof ledger, x: number, dir: 1 | -1) => {
    const size = (n: number) => (n / most) * H
    const done = size(parts.done)
    const edge = x + dir * 14
    const bend = (from: number, to: number) => `C${edge + dir * 220} ${from} ${500 - dir * 260} ${to} 500 ${to}`
    const [top, bottom] = CENTRE
    const bar = (kind: string, at: number, n: number) =>
      n > 0 && <rect className={kind} x={dir === 1 ? x : x - 14} y={at} width={14} height={Math.max(2, size(n))} />
    return (
      <g className={dir === 1 ? 'from-left' : 'from-right'}>
        {done > 0 && (
          <path className="ribbon" d={`M${edge} 0 ${bend(0, top)}L500 ${bottom}C${500 - dir * 260} ${bottom} ${edge + dir * 220} ${done} ${edge} ${done}Z`} />
        )}
        {bar('done', 0, parts.done)}
        {bar('waiting', done + 3, parts.waiting)}
        {bar('open', done + size(parts.waiting) + 6, parts.open)}
      </g>
    )
  }

  return (
    <section className="flow" ref={root}
      aria-label={`${rate}% of ledger entries reconciled. Ledger: ${ledger.done} of ${ledger.total}. Bank: ${bank.done} of ${bank.total}.`}>
      <Side title="Ledger" parts={ledger} />
      <div className="flow-art">
        <svg viewBox={`0 0 1000 ${H + 10}`} preserveAspectRatio="none" aria-hidden="true">
          {side(ledger, 0, 1)}
          {side(bank, 1000, -1)}
        </svg>
        <p className="flow-rate">
          <strong>{state.hasRun ? <Count to={rate} suffix="%" /> : 'Not run'}</strong>
          {state.hasRun && <span>reconciled</span>}
        </p>
      </div>
      <Side title="Bank" parts={bank} />
    </section>
  )
}
