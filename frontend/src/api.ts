// The only place the UI gets data from. On this branch it is the recorded demo.
export type User = { fullName: string; username: string; role: 'ADMIN' | 'ACCOUNTANT'; location: string }
export type Client = { id: string; name: string }
export type Session = { user: User | null }
export type NewUser = User & { cnic: string; password: string }

export type Side = 'ledger' | 'bank'
export type Tx = { id: string; date: string; amount: number; narrative: string; type: 'DEBIT' | 'CREDIT' | string }
export type Match = {
  id: string
  ledger: Tx
  bank: Tx
  confidence: number
  type: 'EXACT_RULE' | 'AI_PROBABILISTIC' | 'FORCE_OVERRIDE'
  status: 'AUTO_RECONCILED' | 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED'
  note: string | null
}
export type Workspace = {
  stage: string | null
  error: string | null
  notice?: string
  hasRun: boolean
  canUndo: boolean
  ledger: Tx[]
  bank: Tx[]
  ledgerFile: string | null
  bankFile: string | null
  matches: Match[]
  unmatchedLedger: Tx[]
  unmatchedBank: Tx[]
  anomalies: { category: string; description: string }[]
  exceptions: { tx: Tx; side: 'LEDGER' | 'BANK'; reason: string; note: string }[]
  policy: { autoConfirm: number; reviewFloor: number; dateToleranceDays: number; candidates: number }
}
export type HistoryRow = {
  date: string; transactions: string; matched: string; rate: string; unmatched: string; status: string
}

export { api } from './demo'
