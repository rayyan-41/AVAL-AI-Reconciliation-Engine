import assert from 'node:assert/strict'
import { test } from 'node:test'
import { api } from './demo.ts'

test('the recorded run plays through without reusing an entry', { timeout: 30_000 }, async () => {
  await api.upload('c', 'ledger')
  await api.upload('c', 'bank')
  await api.reconcile('c')
  let state = await api.workspace('c')
  assert.notEqual(await api.workspace('c'), state) // or the screen stops polling
  while (state.stage) {
    await new Promise(done => setTimeout(done, 200))
    state = await api.workspace('c')
  }
  const pending = state.matches.filter(m => m.status === 'PENDING_REVIEW').map(m => m.id)
  assert.equal(pending.length, 14)

  state = await api.review('c', pending, true)
  state = await api.undo('c')
  assert.equal(state.matches.filter(m => m.status === 'PENDING_REVIEW').length, 14)
  assert.equal(state.canUndo, false)
  state = await api.review('c', pending, true)
  const done = state.matches.filter(m => m.status === 'APPROVED' || m.status === 'AUTO_RECONCILED')
  assert.equal(new Set(done.map(m => m.ledger.id)).size, done.length)
  assert.equal(new Set(done.map(m => m.bank.id)).size, done.length)
  assert.equal(state.unmatchedLedger.length, state.ledger.length - done.length)
})
