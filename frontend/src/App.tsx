import { useEffect, useState } from 'react'
import './App.css'

type HealthState = 'checking' | 'online' | 'offline'

type HealthResponse = {
  status: string
  service: string
}

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

function App() {
  const [healthState, setHealthState] = useState<HealthState>('checking')
  const [serviceName, setServiceName] = useState('relic-backend')

  useEffect(() => {
    let isMounted = true

    fetch(apiBaseUrl + '/api/v1/health')
      .then(async (response) => {
        if (!response.ok) {
          throw new Error('Health request failed with ' + response.status)
        }

        return (await response.json()) as HealthResponse
      })
      .then((payload) => {
        if (!isMounted) return
        setHealthState(payload.status === 'UP' ? 'online' : 'offline')
        setServiceName(payload.service)
      })
      .catch(() => {
        if (isMounted) setHealthState('offline')
      })

    return () => {
      isMounted = false
    }
  }, [])

  const healthLabel = {
    checking: 'Checking API',
    online: 'API online',
    offline: 'API offline',
  }[healthState]

  return (
    <div className="app-shell">
      <header className="topbar">
        <a className="wordmark" href="/" aria-label="RELIC home">
          <span>RELIC</span>
          <small>FOUNDATION / 01</small>
        </a>
        <nav aria-label="Primary navigation">
          <a href="#catalog">Catalog</a>
          <a href="#collections">Collections</a>
          <a href="#orders">Orders</a>
        </nav>
        <span className="environment">LOCAL</span>
      </header>

      <main>
        <section className="hero" aria-labelledby="hero-title">
          <p className="eyebrow">COLLECTIBLE COMMERCE / CORE</p>
          <h1 id="hero-title">Inventory, stories, and limited runs.</h1>
          <p className="hero-copy">
            RELIC is the foundation for a considered marketplace of collectible
            objects and numbered editions.
          </p>
          <div className="hero-meta">
            <a className="text-link" href={apiBaseUrl + '/api/v1/health'} target="_blank" rel="noreferrer">
              Open API health <span aria-hidden="true">↗</span>
            </a>
            <span className={'health-pill ' + healthState}>
              <span className="status-dot" aria-hidden="true" />
              {healthLabel}
            </span>
          </div>
        </section>

        <section className="status-section" aria-labelledby="status-title">
          <div className="section-heading">
            <div>
              <p className="eyebrow">SYSTEM CHECK</p>
              <h2 id="status-title">Foundation status</h2>
            </div>
            <span className="section-index">01 / 03</span>
          </div>

          <div className="status-list">
            <div className="status-row">
              <span className="row-label">REST API</span>
              <strong>{healthState === 'online' ? 'Connected' : healthState === 'checking' ? 'Checking' : 'Unavailable'}</strong>
              <code>/api/v1/health</code>
            </div>
            <div className="status-row">
              <span className="row-label">SERVICE</span>
              <strong>{serviceName}</strong>
              <code>{apiBaseUrl}</code>
            </div>
            <div className="status-row">
              <span className="row-label">DATABASE</span>
              <strong>PostgreSQL</strong>
              <span className="row-note">Infrastructure ready</span>
            </div>
          </div>
        </section>
      </main>

      <footer className="footer">
        <span>RELIC / COLLECTIBLE COMMERCE</span>
        <span>SPRING BOOT + REACT</span>
      </footer>
    </div>
  )
}

export default App

