// The only place the UI gets data from. The portfolio demo will swap in a recorded version of `api`.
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

async function request(path: string, init?: RequestInit): Promise<Response> {
  const res = await fetch('/api' + path, init).catch(() => null)
  if (res?.ok) return res
  let message = 'Cannot reach the AVAL server.'
  try { message = (await res!.json()).title ?? message } catch { /* no JSON error body */ }
  throw new Error(message)
}

async function call<T>(path: string, body?: unknown): Promise<T> {
  const res = await request(path, body === undefined ? undefined : {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  const text = await res.text()
  return (text.startsWith('{') || text.startsWith('[') ? JSON.parse(text) : undefined) as T
}

const at = (client: string) => `/clients/${client}`

export const api = {
  session: () => call<Session>('/session'),
  login: (username: string, password: string) => call<{ user: User }>('/login', { username, password }),
  logout: () => call<void>('/logout', {}),
  register: (user: NewUser) => call<void>('/users', user),
  clients: () => call<Client[]>('/clients'),
  addClient: (name: string) => call<Client>('/clients', { name }),

  workspace: (client: string) => call<Workspace>(`${at(client)}/workspace`),
  history: (client: string) => call<HistoryRow[]>(`${at(client)}/history`),
  upload: async (client: string, side: Side, file: File) => {
    const form = new FormData()
    form.append('file', file)
    return (await request(`${at(client)}/upload/${side}`, { method: 'POST', body: form })).json() as Promise<Workspace>
  },
  reconcile: (client: string) => call<Workspace>(`${at(client)}/reconcile`, {}),
  review: (client: string, ids: string[], approve: boolean) =>
    call<Workspace>(`${at(client)}/review`, { ids, approve }),
  undo: (client: string) => call<Workspace>(`${at(client)}/review/undo`, {}),
  link: (client: string, ledgerId: string, bankId: string, note: string) =>
    call<Workspace>(`${at(client)}/link`, { ledgerId, bankId, note }),
  consolidate: (client: string, ledgerIds: string[], bankIds: string[], tolerancePct: number) =>
    call<Workspace>(`${at(client)}/consolidate`, { ledgerIds, bankIds, tolerancePct }),
  unresolvable: (client: string, ledgerIds: string[], bankIds: string[], reason: string, note: string) =>
    call<Workspace>(`${at(client)}/unresolvable`, { ledgerIds, bankIds, reason, note }),
  dismissAnomalies: (client: string) => call<Workspace>(`${at(client)}/anomalies/dismiss`, {}),
  report: async (client: string) => {
    const res = await request(`${at(client)}/report.csv`)
    const name = /filename="([^"]+)"/.exec(res.headers.get('Content-Disposition') ?? '')?.[1]
    return { name: name ?? 'reconciliation_report.csv', blob: await res.blob() }
  },
  email: (client: string, to: string) => call<void>(`${at(client)}/email`, { to }),
}
