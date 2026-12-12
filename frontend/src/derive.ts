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

export const plain = (word: string) => word.toLowerCase().replace(/[^a-z0-9]/g, '')

/**
 * Splits an imported line into the parts a person reads. Ledger rows arrive as
 * "what | account | who | reference | type | balance", bank rows as "what — who reference".
 */
export function parse(narrative: string) {
  const reference = narrative.match(/\bREF-?\w+/i)?.[0] ?? ''
  if (narrative.includes('|')) {
    const [title, ...rest] = narrative.split('|').map(part => part.trim())
    const account = rest.find(part => /^\d{3,6}$/.test(part)) ?? ''
    const party = rest.find(part => part !== account && part !== reference
      && !/^(debit|credit)$/i.test(part) && !/^-?[\d,.]+$/.test(part)) ?? ''
    return { title, party, reference, account }
  }
  const [title, ...rest] = narrative.replace(reference, '').replace(/[\s-]+$/, '').split(' — ')
  return { title: title.trim(), party: rest.join(' — ').trim(), reference, account: '' }
}

/** Banks cut long names short, so a prefix counts. Null when either side has nothing to compare. */
export function agree(a: string, b: string) {
  const [x, y] = [plain(a), plain(b)]
  return x && y ? x.startsWith(y) || y.startsWith(x) : null
}
