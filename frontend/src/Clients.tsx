import { useEffect, useRef, useState, type FormEvent } from 'react'
import { api, type Client } from './api'
import { gsap, Icon, still, useGSAP } from './motion'

export function Clients() {
  const [clients, setClients] = useState<Client[]>()
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')
  const root = useRef<HTMLElement>(null)

  useEffect(() => {
    api.clients().then(setClients, (e: Error) => setError(e.message))
  }, [])

  // Once, when the list first arrives.
  useGSAP(() => {
    if (!clients || still()) return
    gsap.from('.client', { opacity: 0, y: 24, duration: 0.6, ease: 'out', stagger: { amount: 0.3 }, clearProps: 'all' })
  }, { scope: root, dependencies: [!!clients] })

  async function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    setError('')
    try {
      const client = await api.addClient(String(new FormData(form).get('name')))
      setClients((list = []) => [...list, client].sort((a, b) => a.name.localeCompare(b.name)))
      form.reset()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const shown = clients?.filter(c => c.name.toLowerCase().includes(query.trim().toLowerCase()))

  return (
    <main className="page" ref={root}>
      <h1 className="display">Whose books?</h1>
      <div className="toolbar">
        <label className="searchbox">
          <Icon name="search" />
          <input type="search" aria-label="Search clients" placeholder="Search clients"
            value={query} onChange={e => setQuery(e.target.value)} />
        </label>
        <form className="inline" onSubmit={add}>
          <input name="name" aria-label="New client name" placeholder="New client name" required maxLength={100} />
          <button className="primary">Add client</button>
        </form>
      </div>
      {error && <p className="banner error" role="alert">{error}</p>}
      <ul className="clients">
        {shown?.map(c => (
          <li key={c.id} className="client">
            <a href={`#/client/${c.id}`}>
              <span>{c.name}</span>
              <Icon name="next" />
            </a>
          </li>
        ))}
      </ul>
      {shown?.length === 0 && (
        <p className="empty">{query ? 'No matching clients.' : 'No clients yet. Add your first one above.'}</p>
      )}
    </main>
  )
}
