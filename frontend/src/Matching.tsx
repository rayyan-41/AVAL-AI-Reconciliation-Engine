import { useRef } from 'react'
import { gsap, still, useGSAP } from './motion'

const STAGES = [
  ['PREPARE', 'Preparing entries'],
  ['RULE_MATCH', 'Matching by rules'],
  ['SEMANTIC_MATCH', 'Matching by meaning'],
  ['CLASSIFY', 'Scoring'],
  ['PERSIST', 'Saving'],
]
const WIDTHS = [72, 54, 88, 63, 80, 47, 69]

/** Shown while the engine works: entries from both sides meeting in the middle. */
export function Matching({ stage }: { stage: string | null }) {
  const root = useRef<HTMLElement>(null)
  const current = Math.max(0, STAGES.findIndex(([key]) => key === stage))

  useGSAP(() => {
    if (still()) return
    gsap.utils.toArray<HTMLElement>('.lane').forEach((lane, i) => {
      const [left, right] = lane.querySelectorAll('i')
      gsap.timeline({ repeat: -1, delay: i * 0.21, repeatDelay: 0.3 })
        .fromTo(left, { xPercent: -130, opacity: 0 }, { xPercent: 0, opacity: 1, duration: 0.7, ease: 'out' })
        .fromTo(right, { xPercent: 130, opacity: 0 }, { xPercent: 0, opacity: 1, duration: 0.7, ease: 'out' }, '<')
        .to([left, right], { backgroundColor: '#c0001a', duration: 0.25 })
        .to([left, right], { opacity: 0, duration: 0.35 }, '+=0.35')
    })
  }, { scope: root })

  return (
    <section className="matching" ref={root} aria-live="polite">
      <div className="lanes" aria-hidden="true">
        {WIDTHS.map((w, i) => (
          <div className="lane" key={i}>
            <span><i style={{ width: `${w}%` }} /></span>
            <span><i style={{ width: `${w}%` }} /></span>
          </div>
        ))}
      </div>
      <h2>{STAGES[current][1]}</h2>
      <ol className="pipeline">
        {STAGES.map(([key, label], i) => (
          <li key={key} className={i < current ? 'done' : i === current ? 'active' : ''}>{label}</li>
        ))}
      </ol>
    </section>
  )
}
