import assert from 'node:assert/strict'
import { test } from 'node:test'
import { agree, outcomes, parse, swipeDecision } from './derive.ts'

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

test('both narrative shapes split into readable parts', () => {
  assert.deepEqual(parse('Platform Fees (Shopify) | 6200 | PrimePack Packaging | REF-02672885 | DEBIT | -420,772.16'),
    { title: 'Platform Fees (Shopify)', party: 'PrimePack Packaging', reference: 'REF-02672885', account: '6200' })
  assert.deepEqual(parse('Platform Fees (Shopify) — PrimePack Pa REF-02672885 -'),
    { title: 'Platform Fees (Shopify)', party: 'PrimePack Pa', reference: 'REF-02672885', account: '' })
  assert.equal(parse('CASH WITHDRAWAL').title, 'CASH WITHDRAWAL')
  assert.equal(agree('PrimePack Packaging', 'PrimePack Pa'), true)
  assert.equal(agree('REF-1', 'REF-2'), false)
  assert.equal(agree('', 'x'), null)
})
