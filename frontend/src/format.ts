const money = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const day = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' })

export const amount = (value: number) => money.format(value)
export const date = (iso: string) => day.format(new Date(iso))
export const percent = (ratio: number) => `${Math.round(ratio * 100)}%`
export const words = (code: string) => code.charAt(0) + code.slice(1).toLowerCase().replaceAll('_', ' ')
export const total = (txs: { amount: number }[]) => txs.reduce((sum, t) => sum + Math.abs(t.amount), 0)
export const daysApart = (a: string, b: string) => Math.round(Math.abs(Date.parse(a) - Date.parse(b)) / 86_400_000)
