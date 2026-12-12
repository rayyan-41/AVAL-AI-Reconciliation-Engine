import { useRef, useState } from 'react'
import { api, type User } from './api'
import { gsap, still, useGSAP } from './motion'

// Illustrative entries: which ledger row (left) ties to which bank row (right).
const LEDGER = ['3,200.00', '15,561.06', '7,100.26', '842.50', '5,494.80', '22,661.32']
const BANK = ['15,561.06', '3,200.00', '842.50', '7,100.26', '22,661.32', '5,494.80']
const PAIRS = LEDGER.map((value, from) => ({ from, to: BANK.indexOf(value) }))
const y = (row: number) => 30 + row * 60

/** Ledger amounts tying to bank amounts. Loops by itself, or shows the first `tied` pairs when told how many. */
export function Threads({ tied }: { tied?: number }) {
  const root = useRef<SVGSVGElement>(null)
  useGSAP(() => {
    if (still() || tied !== undefined) return
    const tl = gsap.timeline({ repeat: -1, repeatDelay: 0.6, delay: 0.4 })
    PAIRS.forEach((_, i) => {
      tl.from(`.thread-${i}`, { strokeDashoffset: 1, duration: 0.7, ease: 'inOut' }, i * 0.45)
      tl.from(`.tie-${i}`, { opacity: 0.35, duration: 0.3 }, i * 0.45 + 0.5)
    })
    tl.to('.thread', { opacity: 0, duration: 0.6 }, '+=1.6')
  }, { scope: root })

  return (
    <svg ref={root} className={tied === undefined ? 'threads' : 'threads stepped'} viewBox="0 0 560 360" aria-hidden="true">
      {PAIRS.map(({ from, to }, i) => (
        <g key={i} className={tied !== undefined && i < tied ? 'tied' : undefined}>
          <path className={`thread thread-${i}`} pathLength={1} d={`M150 ${y(from)}C280 ${y(from)} 280 ${y(to)} 410 ${y(to)}`} />
          <g className={`tie-${i}`}>
            <text x={136} y={y(from)} textAnchor="end">{LEDGER[from]}</text>
            <circle cx={150} cy={y(from)} r={4} />
            <circle cx={410} cy={y(to)} r={4} />
            <text x={424} y={y(to)}>{BANK[to]}</text>
          </g>
        </g>
      ))}
    </svg>
  )
}

export function SignIn({ onSignIn }: { onSignIn: (user: User) => void }) {
  const [busy, setBusy] = useState(false)
  const root = useRef<HTMLElement>(null)

  useGSAP(() => {
    if (still()) return
    gsap.from('.demo-entry > *', { opacity: 0, y: 12, duration: 0.45, ease: 'out', stagger: 0.06, clearProps: 'all' })
  }, { scope: root })

  async function enter() {
    setBusy(true)
    onSignIn((await api.login()).user)
  }

  return (
    <main className="signin" ref={root}>
      <section className="brand">
        <p className="wordmark">AIRE</p>
        <Threads />
        <p className="brand-line">Intelligent Reconciliation<br />For Modern Finance.</p>
      </section>
      <div className="demo-entry">
        <h1>Try AIRE</h1>
        <p>A guided demo with a sample retailer's ledger and bank statement: 500 entries against 497.</p>
        <button className="primary large" disabled={busy} onClick={enter}>Open the demo account</button>
        <p className="muted">
          Results are recorded from a real run. Signing up, your own files and email are switched off here.
        </p>
        <a className="link" href="/projects/aval-systems">← Back to the portfolio</a>
      </div>
    </main>
  )
}
