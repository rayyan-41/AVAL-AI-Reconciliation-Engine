import { useCallback, useEffect, useState } from 'react'
import { api, type Session, type User } from './api'
import { Splash } from './Splash'
import { SignIn } from './SignIn'
import { Clients } from './Clients'
import { Workspace } from './Workspace'
import { toTop, useSmoothScroll } from './motion'

const readRoute = () => {
  const [, client, id, tab] = window.location.hash.split('/')
  return client === 'client' && id ? { id, tab: tab || 'overview' } : null
}

export function App() {
  const [booted, setBooted] = useState(false)
  const [session, setSession] = useState<Session>()
  const [error, setError] = useState('')
  const [route, setRoute] = useState(readRoute)
  const boot = useCallback(() => setBooted(true), [])
  useSmoothScroll()

  const load = () => {
    setError('')
    api.session().then(setSession, (e: Error) => setError(e.message))
  }
  useEffect(load, [])
  useEffect(() => {
    const follow = () => setRoute(readRoute())
    window.addEventListener('hashchange', follow)
    return () => window.removeEventListener('hashchange', follow)
  }, [])
  useEffect(() => { toTop() }, [route?.id, route?.tab])

  const setUser = (user: User | null) => setSession({ user })
  const signOut = () => api.logout().then(() => {
    window.location.hash = ''
    setUser(null)
  }, (e: Error) => setError(e.message))

  return (
    <>
      {error ? (
        <main className="notice">
          <p role="alert">{error}</p>
          <button className="primary" onClick={load}>Try again</button>
        </main>
      ) : !session ? null : !session.user ? (
        booted && <SignIn onSignIn={setUser} />
      ) : (
        <>
          <header className="topbar">
            <a href="#/" className="wordmark" aria-label="AIRE, all clients">AIRE</a>
            <span className="tag">Demo</span>
            <span className="who">{session.user.fullName}<small>{session.user.location}</small></span>
            <a className="link" href="/projects/aval-systems">← Portfolio</a>
            <button className="link" onClick={signOut}>Sign out</button>
          </header>
          {route ? <Workspace key={route.id} id={route.id} tab={route.tab} /> : <Clients />}
        </>
      )}
      {!booted && <Splash onDone={boot} />}
    </>
  )
}
