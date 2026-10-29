import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { fetchCatalog, type CatalogProduct } from './api-catalog'
import GoogleLoginButton from './GoogleLoginButton'
import { clearSession, postAuth, readSession, saveSession, type AccountView, type AuthResult } from './auth'
import './App.css'

type HealthState = 'checking' | 'online' | 'offline'
type CatalogState = 'loading' | 'ready' | 'error'

type HealthResponse = {
  status: string
  service: string
}

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
const googleClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID ?? ''

function formatPrice(value: number, currency: string) {
  return new Intl.NumberFormat('vi-VN', {
    style: 'currency',
    currency,
    maximumFractionDigits: 0,
  }).format(value)
}

function App() {
  const [healthState, setHealthState] = useState<HealthState>('checking')
  const [serviceName, setServiceName] = useState('relic-backend')
  const [catalogState, setCatalogState] = useState<CatalogState>('loading')
  const [products, setProducts] = useState<CatalogProduct[]>([])
  const [auth, setAuth] = useState<AuthResult | null>(readSession)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [authBusy, setAuthBusy] = useState(false)
  const [authError, setAuthError] = useState('')
  const [authSuccess, setAuthSuccess] = useState('')

  const onGoogleCredential = useCallback(async (idToken: string) => {
    setAuthBusy(true)
    setAuthError('')
    setAuthSuccess('')
    try {
      if (auth) {
        await postAuth<AccountView>(apiBaseUrl, 'google/link', { idToken }, auth.accessToken)
        setAuthSuccess('Đã liên kết tài khoản Google thành công.')
      } else {
        const result = await postAuth<AuthResult>(apiBaseUrl, 'google', { idToken })
        saveSession(result)
        setAuth(result)
        setAuthSuccess('Đăng nhập Google thành công.')
      }
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : 'Google Login thất bại')
    } finally { setAuthBusy(false) }
  }, [auth])

  const onPasswordLogin = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setAuthBusy(true)
    setAuthError('')
    setAuthSuccess('')
    try {
      const result = await postAuth<AuthResult>(apiBaseUrl, 'login', { email, password })
      saveSession(result)
      setAuth(result)
      setPassword('')
      setAuthSuccess('Đăng nhập thành công.')
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : 'Không thể đăng nhập')
    } finally { setAuthBusy(false) }
  }

  const onLogout = () => {
    clearSession()
    setAuth(null)
    setAuthError('')
    setAuthSuccess('Đã đăng xuất RELIC.')
  }


  useEffect(() => {
    let isMounted = true

    fetch(apiBaseUrl + '/api/v1/health')
      .then(async (response) => {
        if (!response.ok) throw new Error('Health request failed with ' + response.status)
        return (await response.json()) as HealthResponse
      })
      .then((health) => {
        if (!isMounted) return
        setHealthState(health.status === 'UP' ? 'online' : 'offline')
        setServiceName(health.service)
      })
      .catch(() => {
        if (isMounted) setHealthState('offline')
      })

    return () => {
      isMounted = false
    }
  }, [])

  useEffect(() => {
    let isMounted = true

    fetchCatalog(apiBaseUrl)
      .then((catalog) => {
        if (!isMounted) return
        setProducts(catalog.items)
        setCatalogState('ready')
      })
      .catch(() => {
        if (isMounted) setCatalogState('error')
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
          <small>CATALOG / 01</small>
        </a>
        <nav aria-label="Primary navigation">
          <a href="#catalog">Catalog</a>
          <a href="#access">Account</a>
          <a href="#architecture">Architecture</a>
          <a href="#system">System</a>
        </nav>
        <span className="environment">LOCAL</span>
      </header>

      <main>
        <section className="hero" aria-labelledby="hero-title">
          <p className="eyebrow">COLLECTIBLE COMMERCE / MODULAR CORE</p>
          <h1 id="hero-title">Objects worth keeping.</h1>
          <p className="hero-copy">
            RELIC now has a real catalog vertical slice: migrated PostgreSQL schema,
            domain model, query service and public REST read model.
          </p>
          <div className="hero-meta">
            <a className="text-link" href={apiBaseUrl + '/api/v1/products'} target="_blank" rel="noreferrer">
              Open catalog API <span aria-hidden="true">↗</span>
            </a>
            <span className={'health-pill ' + healthState}>
              <span className="status-dot" aria-hidden="true" />
              {healthLabel}
            </span>
          </div>
        </section>

        <section className="auth-section" id="access" aria-labelledby="auth-title">
          <div className="section-heading">
            <div>
              <p className="eyebrow">IDENTITY / GOOGLE OPENID CONNECT</p>
              <h2 id="auth-title">Your RELIC account</h2>
            </div>
            <span className="section-index">AUTH / 01</span>
          </div>
          <div className="auth-grid">
            <div className="auth-panel">
              <h3>{auth ? 'Liên kết Google' : 'Đăng nhập với Google'}</h3>
              <p className="auth-copy">{auth
                ? 'Liên kết Google với tài khoản đang đăng nhập để lần sau vào RELIC bằng một cú nhấp.'
                : 'Sử dụng Google để đăng nhập hoặc tạo tài khoản CUSTOMER mới.'}</p>
              <GoogleLoginButton
                clientId={googleClientId}
                isLinking={Boolean(auth)}
                onCredential={onGoogleCredential}
              />
            </div>
            <div className="auth-panel">
              {auth ? (
                <>
                  <h3>Đã đăng nhập</h3>
                  <p className="auth-account-email">{auth.account.email}</p>
                  <p className="auth-copy">Quyền: {auth.account.roles.join(', ')} · JWT RELIC</p>
                  <button className="auth-submit" type="button" onClick={onLogout}>Đăng xuất</button>
                </>
              ) : (
                <>
                  <h3>Đăng nhập bằng mật khẩu</h3>
                  <p className="auth-copy">Dành cho tài khoản RELIC cũ. Sau khi đăng nhập có thể liên kết Google.</p>
                  <form className="auth-form" onSubmit={onPasswordLogin}>
                    <label>Email<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" /></label>
                    <label>Mật khẩu<input type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={8} required autoComplete="current-password" /></label>
                    <button className="auth-submit" type="submit" disabled={authBusy}>Đăng nhập</button>
                  </form>
                </>
              )}
            </div>
          </div>
          {authBusy && <p className="auth-hint" role="status">Đang xác thực…</p>}
          {authError && <p className="auth-error" role="alert">{authError}</p>}
          {authSuccess && <p className="auth-success" role="status">{authSuccess}</p>}
        </section>

        <section className="catalog-section" id="catalog" aria-labelledby="catalog-title">
          <div className="section-heading">
            <div>
              <p className="eyebrow">CATALOG / LIVE DATA</p>
              <h2 id="catalog-title">Current editions</h2>
            </div>
            <span className="section-index">01 / 03</span>
          </div>

          {catalogState === 'loading' && <p className="empty-state">Loading catalog…</p>}
          {catalogState === 'error' && (
            <p className="empty-state">Catalog is unavailable. Start PostgreSQL and the Spring Boot API.</p>
          )}
          {catalogState === 'ready' && products.length === 0 && (
            <p className="empty-state">The catalog is empty.</p>
          )}

          <div className="product-grid">
            {products.map((product, index) => (
              <article className="product-card" key={product.id}>
                <div className="product-plate" aria-hidden="true">
                  <span>{String(index + 1).padStart(2, '0')}</span>
                  <strong>R</strong>
                </div>
                <div className="product-meta">
                  <span>{product.collection?.name ?? 'Unclassified'}</span>
                  {product.limitedEdition && product.editionSize && (
                    <span>Edition / {product.editionSize}</span>
                  )}
                </div>
                <h3>{product.name}</h3>
                <p>{product.description}</p>
                <div className="product-footer">
                  <strong>{formatPrice(product.price, product.currency)}</strong>
                  <code>{product.slug}</code>
                </div>
              </article>
            ))}
          </div>
        </section>

        <section className="status-section" id="architecture" aria-labelledby="status-title">
          <div className="section-heading">
            <div>
              <p className="eyebrow">ARCHITECTURE BASELINE</p>
              <h2 id="status-title">Modular monolith</h2>
            </div>
            <span className="section-index">02 / 03</span>
          </div>

          <div className="status-list">
            <div className="status-row">
              <span className="row-label">CATALOG</span>
              <strong>Vertical slice active</strong>
              <code>/api/v1/products</code>
            </div>
            <div className="status-row">
              <span className="row-label">SCHEMA</span>
              <strong>Flyway owned</strong>
              <span className="row-note">Hibernate validate only</span>
            </div>
            <div className="status-row">
              <span className="row-label">BOUNDARIES</span>
              <strong>Spring Modulith</strong>
              <span className="row-note">Verified in tests</span>
            </div>
          </div>
        </section>

        <section className="status-section" id="system" aria-labelledby="system-title">
          <div className="section-heading">
            <div>
              <p className="eyebrow">SYSTEM CHECK</p>
              <h2 id="system-title">Runtime status</h2>
            </div>
            <span className="section-index">03 / 03</span>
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
              <span className="row-note">V1 catalog migration</span>
            </div>
          </div>
        </section>
      </main>

      <footer className="footer">
        <span>RELIC / COLLECTIBLE COMMERCE</span>
        <span>SPRING BOOT + MODULITH + REACT</span>
      </footer>
    </div>
  )
}

export default App
