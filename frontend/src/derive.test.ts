import assert from 'node:assert/strict'
import { test } from 'node:test'
import { outcomes, shared, swipeDecision } from './derive.ts'

const pair = (status: string, ledger: string, bank: string) => ({ status, ledger: { id: ledger }, bank: { id: bank } })

test('each entry lands in exactly one outcome', () => {
  const matches = [pair('AUTO_RECONCILED', 'a', 'x'), pair('PENDING_REVIEW', 'b', 'y'),
    pair('PENDING_REVIEW', 'b', 'z'), pair('REJECTED', 'c', 'w')]
  assert.deepEqual(outcomes(4, matches, 'ledger'), { total: 4, done: 1, waiting: 1, open: 2 })
  assert.deepEqual(outcomes(4, matches, 'bank'), { total: 4, done: 1, waiting: 2, open: 1 })
})

test('a swipe needs real travel or a real throw', () => {
  assert.equal(swipeDecision(300, 0, 600), 'approve')
  assert.equal(swipeDecision(-60, -1200, 600), 'reject')
  assert.equal(swipeDecision(60, 0, 600), null)
  assert.equal(swipeDecision(2, 5000, 600), null)
})

test('shared words ignore case and punctuation', () => {
  const words = shared('Rent, REF-1 | DEBIT', 'rent ref-1').filter(w => w.both).map(w => w.text)
  assert.deepEqual(words, ['Rent,', 'REF-1'])
})
