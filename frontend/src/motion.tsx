import { useEffect, useRef } from 'react'
import { useGSAP } from '@gsap/react'
import gsap from 'gsap'
import { CustomEase } from 'gsap/CustomEase'
import { Draggable } from 'gsap/Draggable'
import { Flip } from 'gsap/Flip'
import { InertiaPlugin } from 'gsap/InertiaPlugin'
import Lenis from 'lenis'
import 'lenis/dist/lenis.css'

gsap.registerPlugin(useGSAP, CustomEase, Draggable, Flip, InertiaPlugin)
// Same curves as --ease-out and --ease-in-out in styles.css.
CustomEase.create('out', '0.23,1,0.32,1')
CustomEase.create('inOut', '0.77,0,0.175,1')

export { gsap, useGSAP, Draggable, Flip, InertiaPlugin }

export const still = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches

let lenis: Lenis | undefined

/** Smooth page scrolling, driven by GSAP's ticker. Off when the user asks for less motion. */
export function useSmoothScroll() {
  useEffect(() => {
    if (still()) return
    lenis = new Lenis({ autoRaf: false, allowNestedScroll: true })
    const tick = (seconds: number) => lenis?.raf(seconds * 1000)
    gsap.ticker.add(tick)
    return () => {
      gsap.ticker.remove(tick)
      lenis?.destroy()
      lenis = undefined
    }
  }, [])
}

export const toTop = () => (lenis ? lenis.scrollTo(0, { immediate: true }) : window.scrollTo(0, 0))

/** A number that counts to its value. It is rendered in full first, so it is never stuck at zero. */
export function Count({ to, suffix = '' }: { to: number; suffix?: string }) {
  const node = useRef<HTMLSpanElement>(null)
  useGSAP(() => {
    if (still()) return
    const at = { value: 0 }
    gsap.to(at, {
      value: to, duration: 0.6, ease: 'out',
      onUpdate: () => { node.current!.textContent = Math.round(at.value).toLocaleString('en-US') + suffix },
    })
  }, { dependencies: [to, suffix] })
  return <span ref={node}>{to.toLocaleString('en-US') + suffix}</span>
}

const PATHS = {
  back: 'M15 5l-7 7 7 7',
  next: 'M5 12h14M13 6l6 6-6 6',
  check: 'M5 12.5l4.5 4.5L19 7.5',
  cross: 'M6 6l12 12M18 6L6 18',
  file: 'M7 3h7l5 5v13H7zM14 3v5h5',
  down: 'M12 4v12M6 11l6 6 6-6M5 20h14',
  search: 'M11 4a7 7 0 100 14 7 7 0 000-14zM16 16l4 4',
}

export function Icon({ name }: { name: keyof typeof PATHS }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" aria-hidden="true">
      <path d={PATHS[name]} />
    </svg>
  )
}
