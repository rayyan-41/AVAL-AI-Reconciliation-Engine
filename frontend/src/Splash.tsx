import { useEffect, useRef, useState } from 'react'
import { gsap, still, useGSAP } from './motion'
import { Threads } from './SignIn'

const MESSAGES = [
  'Initializing AVAL AIRE runtime...',
  'Loading vectorization engine...',
  'Connecting to persistence layer...',
  'Verifying secure context...',
  'Ready.',
]

export function Splash({ onDone }: { onDone: () => void }) {
  const [step, setStep] = useState(0)
  const root = useRef<HTMLDivElement>(null)

  useGSAP(() => {
    if (still()) return
    gsap.from('.splash-letter', { yPercent: 110, duration: 0.8, ease: 'out', stagger: 0.07 })
    gsap.from('.splash-rest', { opacity: 0, y: 14, duration: 0.6, ease: 'out', stagger: 0.08, delay: 0.25 })
  }, { scope: root })

  // Same timing as the desktop splash: first tick at 400ms, then every 320ms.
  useEffect(() => {
    const timer = setTimeout(() => {
      if (step < MESSAGES.length) setStep(step + 1)
      else if (still()) onDone()
      else gsap.to(root.current, { yPercent: -100, duration: 0.7, ease: 'inOut', onComplete: onDone })
    }, step === 0 ? 400 : 320)
    return () => clearTimeout(timer)
  }, [step, onDone])

  return (
    <div className="splash" ref={root}>
      <div>
        <h1 className="wordmark" aria-label="AIRE">
          {[...'AIRE'].map((letter, i) => (
            <span key={i} className="splash-clip" aria-hidden="true"><span className="splash-letter">{letter}</span></span>
          ))}
        </h1>
        <p className="splash-version splash-rest">V1.1.0</p>
        <p className="splash-tagline splash-rest">Intelligent Reconciliation<br />For Modern Finance.</p>
      </div>
      {/* One pair ties with each loading step. */}
      <div className="splash-threads"><Threads tied={step === MESSAGES.length ? 6 : step} /></div>
      <p className="splash-log" role="status">{MESSAGES[step - 1] ?? 'Initializing...'}</p>
      <div className="splash-bar" aria-hidden="true" style={{ transform: `scaleX(${step / MESSAGES.length})` }} />
    </div>
  )
}
