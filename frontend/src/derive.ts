// Pure logic behind the visuals, kept apart so `npm test` can check it.
type Pair = { status: string; ledger: { id: string }; bank: { id: string } }

/** Splits one side's entries into reconciled, waiting for review, and everything else. */
export function outcomes(total: number, matches: Pair[], side: 'ledger' | 'bank') {
  const ids = (...statuses: string[]) =>
    new Set(matches.filter(m => statuses.includes(m.status)).map(m => m[side].id))
  const done = ids('AUTO_RECONCILED', 'APPROVED')
  const waiting = [...ids('PENDING_REVIEW')].filter(id => !done.has(id)).length
  return { total, done: done.size, waiting, open: Math.max(0, total - done.size - waiting) }
}

/** Where a released card is heading: its position plus a short projection of the throw. */
export function swipeDecision(x: number, velocity: number, width: number): 'approve' | 'reject' | null {
  const projected = x + velocity * 0.2
  if (Math.abs(x) < 24 || Math.abs(projected) < width * 0.35) return null
  return projected > 0 ? 'approve' : 'reject'
}

const plain = (word: string) => word.toLowerCase().replace(/[^a-z0-9]/g, '')

/** Splits a narrative into words, flagging those the other narrative also has. */
export function shared(narrative: string, other: string) {
  const theirs = new Set(other.split(/\s+/).map(plain).filter(Boolean))
  return narrative.split(/(\s+)/).map(text => ({ text, both: theirs.has(plain(text)) }))
}
