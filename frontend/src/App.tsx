import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { createPortal } from 'react-dom'
import { fetchCatalog, resolveMediaUrl, type CatalogProduct, type CatalogCollection, type CatalogPage } from './api-catalog'
import { protectedApi, type CartView, type OrderView, type PaymentStart, type PaymentStatus } from './api-payment'
import GoogleLoginButton from './GoogleLoginButton'
import { NoticeLink, NoticePanel, CertificatePanel, AdminDropPanel } from './LimitedEditionPanels'
import { AdminCatalogGraphqlPanel } from './AdminCatalogGraphqlPanel'
import { AdminDashboardPanel } from './AdminDashboardPanel'
import {
  AdminInventoryPanel,
  AdminOrdersPanel,
  AdminProductsPanel,
  AdminUsersPanel,
  type AdminProduct,
  type Stock,
} from './AdminPanels'
import { AdminReportsPanel } from './AdminReportsPanel'
import { AdminAnalyticsPanel, TrendingPanel, useProductView } from './AnalyticsPanels'
import { CollectorAssistantPanel } from './CollectorAssistantPanel'
import { PromotionSection, SupportContacts, SupportWidget } from './StorefrontEnhancements'
import VietQrPaymentPanel from './VietQrPaymentPanel'
import { clearSession, postAuth, readSession, saveSession, sessionExpiresAt, SESSION_EXPIRED, type AccountView, type AuthResult } from './auth'
import hero from './assets/relic-gallery-hero.webp'
import fieldRecorderArt from './assets/field-recorder.webp'
import signalFragmentArt from './assets/signal-fragment.webp'
import obsidianRelayArt from './assets/obsidian-relay.webp'
import moonFieldNotesArt from './assets/moon-field-notes.webp'
import ProductNav from './ProductNav'
import './App.css'
import './payment.css'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
const productArtworks = [fieldRecorderArt, signalFragmentArt, obsidianRelayArt, moonFieldNotesArt]
const mondoImage = (file: string) => `/images/${file}`
const mondoGallery = (file: string, spinCount = 0, staticCount = 5) => {
  const dot = file.lastIndexOf('.')
  const stem = file.slice(0, dot)
  const ext = file.slice(dot)
  const spins = Array.from({ length: spinCount }, (_, idx) =>
    mondoImage(`${stem}-spin-${idx + 1}.gif`)
  )
  const secondaries = Array.from({ length: Math.max(0, staticCount - 1) }, (_, idx) =>
    mondoImage(`${stem}-${idx + 2}${ext}`)
  )
  return [mondoImage(file), ...spins, ...secondaries]
}
const mondoRef = (file: string, originalPrice: string, spinCount = 0, staticCount = 5) => ({
  image: mondoImage(file),
  gallery: mondoGallery(file, spinCount, staticCount),
  originalPrice,
})

const referenceProducts: Record<string, { image: string; gallery: string[]; originalPrice: string }> = {
  'mondo-adventure-time-marceline-bubblegum': mondoRef('mondo-adventure-time.jpg', '$155 USD'),
  'mondo-tmnt-michelangelo-timed-edition': mondoRef('mondo-tmnt-michelangelo.jpg', '$250 USD'),
  'mondo-gargoyles-goliath-limited-edition': mondoRef('mondo-gargoyles-goliath.jpg', '$350 USD', 4),
  'mondo-galactus-comic-deco': mondoRef('mondo-galactus.jpg', '$190 USD', 1),
  'goofy-powerline-max-figure-set': mondoRef('goofy-figures.jpg', '$160 USD', 4),
  'xmen-beast-figure-limited': mondoRef('beast-figure.jpg', '$255 USD', 2),
  'superman-animated-series-figure': mondoRef('superman-figure.jpg', '$235 USD', 2),
  'over-garden-wall-chapter-2-set': mondoRef('garden-wall-figures.jpg', '$120 USD', 1),
  'harley-quinn-poison-ivy-figure-set': mondoRef('harley-ivy-set.jpg', '$150 USD', 4),
  'batman-two-face-figure-limited': mondoRef('two-face-figure.jpg', '$235 USD', 1),
  'doctor-doom-soft-vinyl-comic-deco': mondoRef('doom-vinyl.jpg', '$185 USD'),
  'ultraman-jirahs-soft-vinyl': mondoRef('jirahs-vinyl.jpg', '$190 USD'),
  'ultraman-soft-vinyl-1966': mondoRef('ultraman-1966-vinyl.jpg', '$120 USD'),
  'godzilla-hedorah-soft-vinyl-set': mondoRef('godzilla-hedorah-set.jpg', '$250 USD', 2),
  'adventure-time-poster-timed-edition': mondoRef('adventure-time-poster.png', '$65 USD'),
  'street-fighter-poster': mondoRef('street-fighter-poster.png', '$90 USD'),
  'ultraman-vs-jirahs-poster': mondoRef('ultraman-jirahs-poster.png', '$90 USD'),
  'godzilla-minus-one-poster': mondoRef('godzilla-minus-one-poster.png', '$90 USD'),
}

const localArtworkBySlug: Record<string, string> = {
  'field-recorder-miniature': fieldRecorderArt,
  'signal-fragment-03': signalFragmentArt,
  'obsidian-relay-model': obsidianRelayArt,
  'moon-phase-field-notes': moonFieldNotesArt,
}
const artworkFor = (product: CatalogProduct, index: number) =>
  resolveMediaUrl(base, product.primaryImageUrl)
  ?? resolveMediaUrl(base, product.images?.[0]?.imageUrl)
  ?? referenceProducts[product.slug]?.image
  ?? localArtworkBySlug[product.slug]
  ?? productArtworks[index % productArtworks.length]
const galleryFor = (product: CatalogProduct, index: number) => {
  const uploaded = (product.images ?? [])
    .map(img => resolveMediaUrl(base, img.imageUrl))
    .filter((url): url is string => !!url)
  if (uploaded.length > 0) return uploaded
  return referenceProducts[product.slug]?.gallery ?? [artworkFor(product, index)]
}
const artworkForCollection = (slug: string, index: number, products: CatalogProduct[]) => {
  const firstProduct = products.find(product => product.collection?.slug === slug)
  return firstProduct ? artworkFor(firstProduct, index) : productArtworks[index % productArtworks.length]
}
const money = (n: number, currency = 'VND') => new Intl.NumberFormat('vi-VN', { style: 'currency', currency, maximumFractionDigits: 0 }).format(n)
const navigate = (path: string) => { window.location.hash = '#/' + path.replace(/^\/+/, '') }
function getHashSearch() {
  const hash = window.location.hash.replace(/^#\/?/, '')
  const queryStart = hash.indexOf('?')
  return queryStart < 0 ? '' : new URLSearchParams(hash.slice(queryStart + 1)).get('q') ?? ''
}
function getPage() { const hash = window.location.hash.replace(/^#\/?/, ''); return hash.split('?')[0] || 'home' }
const role = (auth: AuthResult | null, key: string) => !!auth?.account.roles.includes(key)
const paymentStatusMeta = (status?: string) => {
  switch (status) {
    case 'SUCCEEDED':
      return { tone: 'success', icon: '✓', label: 'Thanh toán thành công', description: 'VNPay đã xác nhận giao dịch. Đơn hàng đang được chuẩn bị.' }
    case 'FAILED':
      return { tone: 'failure', icon: '!', label: 'Thanh toán chưa hoàn tất', description: 'Giao dịch chưa được xác nhận. Bạn có thể kiểm tra lại hoặc quay về đơn hàng.' }
    default:
      return { tone: 'pending', icon: '…', label: 'Đang chờ thanh toán', description: 'Hệ thống đang chờ IPN hoặc kết quả đối soát từ VNPay. Không thực hiện thanh toán lại khi chưa biết kết quả.' }
  }
}

type DetailedOrder = OrderView & { items: { productId: string; name: string; quantity: number; lineTotal: number }[]; createdAt: string }
type Drop = { id: string; slug: string; name: string; description: string; productId: string; editionSize: number; perAccountLimit: number; opensAt: string; closesAt: string; status: string }
type GuestCartItem = { productId: string; name: string; quantity: number; currency: string; unitPrice: number }
const GUEST_CART_KEY = 'relic-guest-cart-v1'
const AUTH_RETURN_KEY = 'relic-auth-return-v1'
let memoryGuestCart: GuestCartItem[] = []

function readGuestCart(): GuestCartItem[] {
  try {
    const raw = sessionStorage.getItem(GUEST_CART_KEY)
    if (!raw) return memoryGuestCart
    const value = JSON.parse(raw) as GuestCartItem[]
    memoryGuestCart = Array.isArray(value) ? value.filter(item =>
      typeof item?.productId === 'string' && typeof item.name === 'string'
      && Number.isInteger(item.quantity) && item.quantity > 0
      && typeof item.currency === 'string' && Number.isFinite(item.unitPrice) && item.unitPrice >= 0
    ) : []
    return memoryGuestCart
  } catch {
    return memoryGuestCart
  }
}

function saveGuestCart(items: GuestCartItem[]) {
  memoryGuestCart = items
  try { sessionStorage.setItem(GUEST_CART_KEY, JSON.stringify(items)) }
  catch { /* The in-memory cart remains usable for this page session. */ }
}

function guestCartView(items: GuestCartItem[]): CartView {
  const totals = new Map<string, number>()
  const cartItems = items.map(item => {
    const lineTotal = item.unitPrice * item.quantity
    totals.set(item.currency, (totals.get(item.currency) ?? 0) + lineTotal)
    return { productId: item.productId, name: item.name, quantity: item.quantity, currency: item.currency, lineTotal }
  })
  return {
    cartId: null,
    totalQuantity: items.reduce((total, item) => total + item.quantity, 0),
    items: cartItems,
    totals: [...totals].map(([currency, amount]) => ({ currency, amount })),
  }
}

function combineCartViews(serverCart: CartView, guestItems: GuestCartItem[]): CartView {
  const items = new Map(serverCart.items.map(item => [item.productId, { ...item }]))
  for (const guest of guestItems) {
    const existing = items.get(guest.productId)
    if (existing) {
      existing.quantity += guest.quantity
      existing.lineTotal += guest.unitPrice * guest.quantity
    } else {
      items.set(guest.productId, {
        productId: guest.productId,
        name: guest.name,
        quantity: guest.quantity,
        currency: guest.currency,
        lineTotal: guest.unitPrice * guest.quantity,
      })
    }
  }
  const cartItems = [...items.values()]
  const totals = new Map<string, number>()
  for (const item of cartItems) totals.set(item.currency, (totals.get(item.currency) ?? 0) + item.lineTotal)
  return {
    cartId: serverCart.cartId,
    totalQuantity: cartItems.reduce((total, item) => total + item.quantity, 0),
    items: cartItems,
    totals: [...totals].map(([currency, amount]) => ({ currency, amount })),
  }
}

function takeAuthReturnPath(): string | null {
  try {
    const path = sessionStorage.getItem(AUTH_RETURN_KEY)
    sessionStorage.removeItem(AUTH_RETURN_KEY)
    return path === 'cart' ? path : null
  } catch {
    return null
  }
}

async function publicJson<T>(path: string): Promise<T> {
  const response = await fetch(`${base}/api/v1/${path}`)
  if (!response.ok) throw new Error(`API ${response.status}`)
  return await response.json() as T
}

// Remount toàn bộ phần dữ liệu riêng tư khi JWT thay đổi; request cũ không thể ghi vào UI tài khoản mới.
function App() {
  const [auth, setAuth] = useState<AuthResult | null>(readSession)
  const [expired, setExpired] = useState(false)
  useEffect(() => {
    if (!auth) return
    const expire = () => {
      if (!sessionExpiresAt(auth)) return
      clearSession(); setAuth(null); setExpired(true); navigate('login')
    }
    const onExpired = (e: Event) => {
      if ((e as CustomEvent<string>).detail === auth.accessToken) expire()
    }
    const check = () => { const deadline = sessionExpiresAt(auth); if (deadline > 0 && Date.now() >= deadline) expire() }
    const timer = window.setTimeout(check, Math.max(0, sessionExpiresAt(auth) - Date.now()))
    window.addEventListener(SESSION_EXPIRED, onExpired)
    window.addEventListener('focus', check)
    document.addEventListener('visibilitychange', check)
    return () => { window.clearTimeout(timer); window.removeEventListener(SESSION_EXPIRED, onExpired); window.removeEventListener('focus', check); document.removeEventListener('visibilitychange', check) }
  }, [auth])
  return <RelicApp key={auth?.accessToken ?? 'guest'} auth={auth} setAuth={next => { setExpired(false); setAuth(next) }} expired={expired}/>
}
function RelicApp({ auth, setAuth, expired }: { auth: AuthResult | null; setAuth: (value: AuthResult | null) => void; expired: boolean }) {
  const [page, setPage] = useState(getPage)
  const [theme, setTheme] = useState<'dark' | 'light'>(() => {
    try { return localStorage.getItem('relic-theme') === 'light' ? 'light' : 'dark' }
    catch { return 'dark' }
  })
  useEffect(() => {
    document.documentElement.dataset.theme = theme
    document.documentElement.style.colorScheme = theme
    try { localStorage.setItem('relic-theme', theme) } catch { /* Theme still works for this page session. */ }
  }, [theme])
  const shopRoute = page === 'catalog' || page.startsWith('catalog/')
  const navIsActive = (route: 'home' | 'catalog' | 'collections' | 'drops') => {
    if (route === 'catalog') return shopRoute || page.startsWith('product/')
    if (route === 'collections') return page === 'collections' || page.startsWith('collection/')
    return page === route
  }
  const [googleClientId, setGoogleClientId] = useState('')
  const [googleConfigError, setGoogleConfigError] = useState(false)
  useEffect(() => {
    let live = true
    void publicJson<{ googleClientId: string }>('auth/config').then(r => { if (live) setGoogleClientId(r.googleClientId) }).catch(() => { if (live) setGoogleConfigError(true) })
    return () => { live = false }
  }, [])
  const [products, setProducts] = useState<CatalogProduct[]>([])
  const [collections, setCollections] = useState<CatalogCollection[]>([])
  const [drops, setDrops] = useState<Drop[]>([])
  const [stocks, setStocks] = useState<Record<string, Stock>>({})
  const [cart, setCart] = useState<CartView | null>(() => guestCartView(readGuestCart()))
  const guestMergeInFlight = useRef<Promise<CartView> | null>(null)
  const [orders, setOrders] = useState<DetailedOrder[]>([])
  const [payment, setPayment] = useState<PaymentStatus | null>(null)
  const orderKey = `relic-order:${auth?.account.id ?? 'guest'}`
  const [orderId, setOrderId] = useState(() => { try { return sessionStorage.getItem(orderKey) || '' } catch { return '' } })
  const [returnRef, setReturnRef] = useState(() => new URLSearchParams(window.location.search).get('txnRef') || '')
  const [returnError, setReturnError] = useState('')
  const [paymentConfigured, setPaymentConfigured] = useState<boolean | null>(null)
  const [checkoutMethod, setCheckoutMethod] = useState<'VIETQR' | 'VNPAY'>('VIETQR')
  const [stockFresh, setStockFresh] = useState(false)
  const [stockUpdated, setStockUpdated] = useState<number | null>(null)
  const stockSequence = useRef(0)
  const [adminProducts, setAdminProducts] = useState<AdminProduct[]>([])
  const [search, setSearch] = useState(getHashSearch)
  const [catalogPage, setCatalogPage] = useState(0)
  const [catalogRevision, setCatalogRevision] = useState(0)
  const [catalogResult, setCatalogResult] = useState<{key: string; data: CatalogPage | null; error: boolean} | null>(null)
  const catalogRoute = shopRoute || page.startsWith('collection/')
  const collectionSlug = catalogRoute && page.includes('/') ? page.split('/')[1] : undefined
  const catalogKey = JSON.stringify([page, search, catalogPage, catalogRevision])
  const displayedCatalog = catalogRoute && catalogResult?.key === catalogKey ? catalogResult : null
  useEffect(() => {
    if (!catalogRoute) return
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      void fetchCatalog(base, {page: catalogPage, q: search, collection: collectionSlug, signal: controller.signal})
        .then(data => { if (!controller.signal.aborted) setCatalogResult({key: catalogKey, data, error: false}) })
        .catch(() => { if (!controller.signal.aborted) setCatalogResult({key: catalogKey, data: null, error: true}) })
    }, 250)
    return () => { window.clearTimeout(timer); controller.abort() }
  }, [catalogRoute, catalogKey, catalogPage, search, collectionSlug])
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [health, setHealth] = useState('...')
  const [copiedOrder, setCopiedOrder] = useState(false)
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)
  const paymentReturn = useMemo(() => new URLSearchParams(window.location.search).get('vnpayReturn'), [])

  function submitSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const query = search.trim()
    const target = `#/catalog${query ? `?q=${encodeURIComponent(query)}` : ''}`
    setSearch(query)
    setCatalogPage(0)
    setMobileMenuOpen(false)
    if (window.location.hash === target) setCatalogRevision(revision => revision + 1)
    else window.location.hash = target
  }

  useEffect(() => {
    const listener = () => {
      setPage(getPage())
      setCatalogPage(0)
      setSearch(getHashSearch())
      setMobileMenuOpen(false)
      window.scrollTo({ top: 0, behavior: 'instant' as ScrollBehavior })
    }
    addEventListener('hashchange', listener)
    return () => removeEventListener('hashchange', listener)
  }, [])

  useEffect(() => {
    if (!page.startsWith('order/')) return
    const viewedOrderId = page.slice(6)
    if (viewedOrderId && viewedOrderId !== orderId) {
      setOrderId(viewedOrderId)
      sessionStorage.setItem(orderKey, viewedOrderId)
    }
  }, [page, orderId, orderKey])

  const reloadCatalog = useCallback(async () => {
    const data = await fetchCatalog(base)
    setProducts(data.items)
    const list = await publicJson<CatalogCollection[]>('collections')
    const dropList = await publicJson<Drop[]>('drops').catch(() => [])
    setDrops(dropList)
    setCollections(list)
    // Tồn kho được cập nhật độc lập bằng batch endpoint, không gọi 48 request.
  }, [])

  useEffect(() => {
    void reloadCatalog().catch(e => setError(e instanceof Error ? e.message : 'Không tải được sản phẩm'))
    void publicJson<{ status: string }>('health').then(d => setHealth(d.status)).catch(() => setHealth('OFFLINE'))
  }, [reloadCatalog])

  const reloadPrivate = useCallback(async (current: AuthResult) => {
    let [cartData, orderData] = await Promise.all([
      protectedApi<CartView>(base, 'cart', current),
      protectedApi<DetailedOrder[]>(base, 'orders', current).catch(() => []),
    ])
    let pendingGuestItems = readGuestCart()
    if (pendingGuestItems.length) {
      if (!guestMergeInFlight.current) {
        guestMergeInFlight.current = (async () => {
          let mergedCart = cartData
          let remaining = readGuestCart()
          setCart(combineCartViews(mergedCart, remaining))
          for (const item of remaining) {
            const existingQuantity = mergedCart.items.find(cartItem => cartItem.productId === item.productId)?.quantity ?? 0
            if (existingQuantity + item.quantity > 99) {
              throw new Error(`Không thể gộp giỏ hàng: số lượng ${item.name} vượt quá giới hạn 99 sản phẩm.`)
            }
            mergedCart = await protectedApi<CartView>(base, 'cart/items', current, 'POST', {
              productId: item.productId,
              quantity: item.quantity,
            })
            remaining = remaining.filter(guestItem => guestItem.productId !== item.productId)
            saveGuestCart(remaining)
            setCart(combineCartViews(mergedCart, remaining))
          }
          return mergedCart
        })()
      }
      try { cartData = await guestMergeInFlight.current }
      finally { guestMergeInFlight.current = null }
    }
    setCart(cartData); setOrders(orderData)
  }, [])

  useEffect(() => {
    if (!auth) { setCart(guestCartView(readGuestCart())); setOrders([]); setAdminProducts([]); return }
    void reloadPrivate(auth).catch(e => setError(e instanceof Error ? e.message : 'Không thể tải giỏ hàng tài khoản.'))
    if (role(auth, 'ADMIN') || role(auth, 'MERCHANT')) {
      void protectedApi<AdminProduct[]>(base, 'admin/products', auth).then(setAdminProducts).catch(() => {})
    }
    let live = true
    if (orderId && !returnRef) void protectedApi<PaymentStatus>(base, `payments/orders/${orderId}`, auth).then(r => { if (live) setPayment(r) }).catch(() => {})
    return () => { live = false }
  }, [auth, reloadPrivate, orderId, returnRef])

  useEffect(() => {
    if (!auth || page !== 'checkout') return
    let live = true
    void protectedApi<{ configured: boolean }>(base, 'payments/vnpay/configured', auth).then(r => { if (live) setPaymentConfigured(r.configured) }).catch(() => { if (live) setPaymentConfigured(null) })
    return () => { live = false }
  }, [auth, page])

  // Không tin mã đơn lưu ở tab trước; backend xác minh txnRef thuộc tài khoản hiện tại.
  useEffect(() => {
    if (!auth || !returnRef || page !== 'payment') return
    let live = true
    void protectedApi<PaymentStatus>(base, `payments/references/${encodeURIComponent(returnRef)}`, auth).then(r => {
      if (!live) return
      setPayment(r); setOrderId(r.orderId); sessionStorage.setItem(orderKey, r.orderId); setReturnRef(''); setReturnError('')
      const url = new URL(window.location.href)
      for (const key of ['vnpayReturn','txnRef','code']) url.searchParams.delete(key)
      history.replaceState(null, '', url)
    }).catch(() => { if (live) setReturnError('Không tìm thấy giao dịch của tài khoản này hoặc kết nối lỗi. Kiểm tra lại trong Đơn hàng.') })
    return () => { live = false }
  }, [auth, returnRef, page, orderKey])

  useEffect(() => {
    if (page !== 'payment' || !orderId || !auth || returnRef) return
    if (payment?.orderId === orderId && (payment.status === 'SUCCEEDED' || payment.status === 'FAILED')) return
    let live = true; let inFlight = false
    const timer = setInterval(() => {
      if (inFlight || document.hidden) return
      inFlight = true
      void protectedApi<PaymentStatus>(base, `payments/orders/${orderId}`, auth)
        .then(res => {
          if (!live) return
          setPayment(res)
          if (res.status === 'SUCCEEDED' || res.status === 'FAILED') {
            void reloadPrivate(auth)
          }
        })
        .catch(() => {}).finally(() => { inFlight = false })
    }, 3000)
    return () => { live = false; clearInterval(timer) }
  }, [page, orderId, auth, payment?.status, payment?.orderId, reloadPrivate, returnRef])

  const run = async (action: () => Promise<void>) => {
    setError(''); setMessage(''); setBusy(true)
    try { await action() }
    catch (e) { setError(e instanceof Error ? e.message : 'Có lỗi xảy ra. Vui lòng thử lại.') }
    finally { setBusy(false) }
  }
  const signInGoogle = useCallback((idToken: string) => {
    void run(async () => {
      if (auth) {
        await postAuth<AccountView>(base, 'google/link', { idToken }, auth.accessToken)
        setMessage('Đã liên kết tài khoản Google.')
      } else {
        const result = await postAuth<AuthResult>(base, 'google', { idToken })
        saveSession(result); setAuth(result)
        const returnPath = takeAuthReturnPath()
        setMessage(returnPath ? 'Đăng nhập thành công. Giỏ hàng của bạn đã được giữ lại.' : 'Đăng nhập Google thành công.')
        navigate(returnRef ? 'payment' : returnPath ?? 'account')
      }
    })
  }, [auth, returnRef, setAuth])

  const passwordAuth = (mode: 'login' | 'register', event: FormEvent) => {
    event.preventDefault()
    void run(async () => {
      const result = await postAuth<AuthResult>(base, mode, { email, password })
      saveSession(result); setAuth(result); setPassword('')
      const returnPath = takeAuthReturnPath()
      setMessage(returnPath ? 'Đăng nhập thành công. Giỏ hàng của bạn đã được giữ lại.' : 'Đăng nhập RELIC thành công.')
      navigate(returnRef ? 'payment' : returnPath ?? 'account')
    })
  }

  const withAuth = async (fn: (current: AuthResult) => Promise<void>) => {
    if (!auth) { navigate('login'); setMessage('Hãy đăng nhập trước khi mua hàng.'); return }
    await run(() => fn(auth))
  }

  const addToCart = (product: CatalogProduct) => {
    if (!auth) {
      const items = readGuestCart()
      const existing = items.find(item => item.productId === product.id)
      const next = existing
        ? items.map(item => item.productId === product.id ? { ...item, quantity: Math.min(item.quantity + 1, 99) } : item)
        : [...items, { productId: product.id, name: product.name, quantity: 1, currency: product.currency, unitPrice: product.price }]
      saveGuestCart(next); setCart(guestCartView(next)); setMessage(`Đã thêm ${product.name} vào giỏ.`)
      return
    }
    void withAuth(async current => {
      setCart(await protectedApi<CartView>(base, 'cart/items', current, 'POST', { productId: product.id, quantity: 1 }))
      setMessage(`Đã thêm ${product.name} vào giỏ.`)
    })
  }
  const changeQuantity = (productId: string, quantity: number) => {
    if (!auth) {
      const next = quantity <= 0
        ? readGuestCart().filter(item => item.productId !== productId)
        : readGuestCart().map(item => item.productId === productId ? { ...item, quantity: Math.min(quantity, 99) } : item)
      saveGuestCart(next); setCart(guestCartView(next))
      return
    }
    void withAuth(async current => {
      const path = `cart/items/${productId}`
      setCart(await protectedApi<CartView>(base, path, current, quantity <= 0 ? 'DELETE' : 'PUT', quantity <= 0 ? undefined : { quantity }))
    })
  }
  const clearCart = () => {
    if (!auth) {
      saveGuestCart([]); setCart(guestCartView([]))
      setMessage('Đã xóa toàn bộ giỏ hàng.')
      return
    }
    void withAuth(async current => {
      setCart(await protectedApi<CartView>(base, 'cart', current, 'DELETE'))
      setMessage('Đã xóa toàn bộ giỏ hàng.')
    })
  }
  const checkout = () => {
    if (!auth) {
      if (!cart?.items.length) { setMessage('Hãy thêm sản phẩm vào giỏ trước khi đặt hàng.'); navigate('cart'); return }
      try { sessionStorage.setItem(AUTH_RETURN_KEY, 'cart') } catch { /* The cart remains available in this tab. */ }
      setMessage('Hãy đăng nhập để tiếp tục đặt hàng. Giỏ hàng của bạn sẽ được giữ lại.')
      navigate('login')
      return
    }
    void withAuth(async current => {
    try {
      const order = await protectedApi<OrderView>(base, 'orders/checkout', current, 'POST')
      setReturnRef(''); setOrderId(order.orderId); sessionStorage.setItem(orderKey, order.orderId)
      setPayment(null); setCheckoutMethod('VIETQR'); await reloadPrivate(current); navigate('checkout')
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e)
      if (msg.includes('ORDER_PRICE_CHANGED')) {
        setError('Giá sản phẩm trong giỏ đã thay đổi. Hệ thống đã cập nhật snapshot giá mới nhất, vui lòng kiểm tra lại trước khi đặt hàng.')
        await reloadPrivate(current)
        return
      }
      if (msg.includes('ORDER_INSUFFICIENT_STOCK') || msg.includes('ORDER_STOCK_UNAVAILABLE')) {
        setError('Sản phẩm trong giỏ đã hết hàng hoặc không đủ tồn kho khả dụng. Vui lòng giảm số lượng.')
        await reloadCatalog()
        await reloadPrivate(current)
        return
      }
      throw e
    } finally { window.dispatchEvent(new Event('relic-stock-refresh')) }
  })
  }
  const beginPayment = (targetOrderId = orderId) => void withAuth(async current => {
    if (!targetOrderId) throw new Error('Chưa có đơn hàng để thanh toán')
    let result: PaymentStart
    try {
      result = await protectedApi<PaymentStart>(base, `payments/vnpay/orders/${targetOrderId}`, current, 'POST')
    } catch (error) {
      if (error instanceof Error && error.message.includes('VNPAY_TMN_CODE')) {
        throw new Error('VNPay Sandbox chưa được cấu hình đúng. Kiểm tra Merchant Code, Hash Secret và Return URL ở backend.')
      }
      throw error
    }
    const url = new URL(result.paymentUrl)
    // Khớp ALLOWED_PAY_URLS ở backend: VNPay cấp một trong hai miền sandbox tùy đợt cấp merchant.
    const sandboxOrigins = ['https://sandbox.vnpayment.vn', 'https://sandbox.vnpaytest.vn']
    if (!sandboxOrigins.includes(url.origin) || url.pathname !== '/paymentv2/vpcpay.html')
      throw new Error('VNPay URL không khớp miền Sandbox')
    window.location.assign(result.paymentUrl)
  })
  const refreshPayment = () => void withAuth(async current => {
    if (returnRef) { const r = await protectedApi<PaymentStatus>(base, `payments/references/${encodeURIComponent(returnRef)}`, current); setPayment(r); setOrderId(r.orderId); setReturnRef(''); setReturnError(''); sessionStorage.setItem(orderKey, r.orderId); const url = new URL(window.location.href); for (const key of ['vnpayReturn','txnRef','code']) url.searchParams.delete(key); history.replaceState(null,'',url) }
    else if (orderId) setPayment(await protectedApi<PaymentStatus>(base, `payments/orders/${orderId}`, current))
    await reloadPrivate(current); setMessage('Đã cập nhật trạng thái thanh toán.')
  })
  const copyOrderId = async () => {
    if (!orderId) return
    try {
      await navigator.clipboard.writeText(orderId)
      setCopiedOrder(true)
      window.setTimeout(() => setCopiedOrder(false), 1800)
    } catch {
      setError('Không thể sao chép mã đơn hàng trên trình duyệt này.')
    }
  }
  const cancelOrder = (id: string) => void withAuth(async current => {
    await protectedApi(base, `orders/${id}/cancel`, current, 'POST')
    await reloadPrivate(current); window.dispatchEvent(new Event('relic-stock-refresh')); setMessage('Đơn hàng đã được hủy.')
  })
  const continueCheckout = (id: string) => {
    setReturnRef(''); setPayment(null); setOrderId(id)
    setCheckoutMethod('VIETQR')
    sessionStorage.setItem(orderKey, id)
    navigate('checkout')
  }
  const refreshAdminData = useCallback(async (current: AuthResult) => {
    setAdminProducts(await protectedApi<AdminProduct[]>(base, 'admin/products', current))
  }, [])
  const visible = displayedCatalog?.data?.items ?? []
  const detailSlug = page.startsWith('product/') ? page.slice(8) : ''
  const listedProduct = detailSlug ? products.find(p => p.slug === detailSlug) : undefined
  const [remoteDetail, setRemoteDetail] = useState<{ slug: string; product: CatalogProduct | null } | null>(null)
  // Trending có thể chứa sản phẩm ngoài 48 item đầu; đọc trực tiếp theo slug thay vì hiện trang trắng.
  useEffect(() => {
    if (!detailSlug || listedProduct) return
    let cancelled = false
    void publicJson<CatalogProduct>(`products/${encodeURIComponent(detailSlug)}`).then(product => {
      if (!cancelled) setRemoteDetail({ slug: detailSlug, product })
    }).catch(() => { if (!cancelled) setRemoteDetail({ slug: detailSlug, product: null }) })
    return () => { cancelled = true }
  }, [detailSlug, listedProduct])
  const detail = remoteDetail?.slug === detailSlug ? remoteDetail : null
  const activeProduct = listedProduct ?? detail?.product
  const activeProductId = activeProduct?.id
  // Poll một batch mỗi 5 giây khi tab hiển thị. Cập nhật ngay khi focus/checkout/cancel.
  const stockIds = useMemo(() => [...new Set([...(catalogRoute ? (displayedCatalog?.data?.items ?? []) : products).map(p => p.id), ...(page === 'admin/inventory' ? adminProducts.map(p => p.id) : []), ...(activeProductId ? [activeProductId] : [])])].sort().join(','), [products, adminProducts, activeProductId, page, catalogRoute, displayedCatalog])
  useEffect(() => {
    if (!stockIds) return
    setStockFresh(false)
    let live = true
    let busy = false
    let again = false
    let controller: AbortController | undefined
    const refresh = async () => {
      if (document.hidden) return
      if (busy) { again = true; return }
      busy = true; controller = new AbortController()
      const generation = ++stockSequence.current
      try {
        const ids = stockIds.split(','); const batches: string[][] = []
        for (let i=0;i<ids.length;i+=50) batches.push(ids.slice(i,i+50))
        const rows = (await Promise.all(batches.map(async batch => {
          const response = await fetch(`${base}/api/v1/inventory/batch?${new URLSearchParams(batch.map(id => ['ids',id]))}`, { cache: 'no-store', signal: AbortSignal.any([controller!.signal, AbortSignal.timeout(5000)]) })
          if (!response.ok) throw new Error(`Stock HTTP ${response.status}`)
          return await response.json() as Stock[]
        }))).flat()
        if (live && generation === stockSequence.current) { setStocks(Object.fromEntries(rows.map(row => [row.productId,row]))); setStockFresh(true); setStockUpdated(Date.now()) }
      } catch { if (live) setStockFresh(false) }
      finally { busy = false; if (live && again) { again = false; void refresh() } }
    }
    void refresh()
    const trigger = () => { void refresh() }
    const timer = window.setInterval(trigger, 5000)
    window.addEventListener('focus', trigger); window.addEventListener('relic-stock-refresh', trigger); document.addEventListener('visibilitychange', trigger)
    return () => { live = false; controller?.abort(); window.clearInterval(timer); window.removeEventListener('focus', trigger); window.removeEventListener('relic-stock-refresh', trigger); document.removeEventListener('visibilitychange', trigger) }
  }, [stockIds])
  const activeStock = activeProduct ? stocks[activeProduct.id] : undefined
  useProductView(activeProduct?.id, auth)
  const orderDetail = page.startsWith('order/') ? orders.find(o => o.orderId === page.slice(6)) : null
  const checkoutOrder = orders.find(o => o.orderId === orderId)
  const currentPayment = !returnRef && payment?.orderId === orderId ? payment : null
  useEffect(() => {
    if (currentPayment && currentPayment.status !== 'FAILED') setCheckoutMethod('VNPAY')
  }, [currentPayment?.txnRef, currentPayment?.status])
  const paymentMeta = paymentStatusMeta(currentPayment?.status)
  const activeReferenceProduct = activeProduct ? referenceProducts[activeProduct.slug] : undefined
  const admin = role(auth, 'ADMIN'); const merchant = admin || role(auth, 'MERCHANT')
  const featuredProduct = products[0]
  const featuredStock = featuredProduct ? stocks[featuredProduct.id] : undefined
  const card = (p: CatalogProduct, index: number) => {
    const stock = stocks[p.id]
    const referenceProduct = referenceProducts[p.slug]
    const posterProduct = p.collection?.slug === 'poster-editions'
    const totalEd = p.editionSize ?? stock?.onHand ?? 12
    const avail = stock?.available ?? 0
    const pct = totalEd > 0 ? Math.max(0, Math.min(100, Math.round((avail / totalEd) * 100))) : 0
    const soldOut = stockFresh && stock && avail <= 0
    const lowStock = stockFresh && stock && avail > 0 && avail <= Math.max(3, Math.ceil(totalEd * 0.25))
    return <article className="product-tile" key={p.id}>
      <a href={`#/product/${p.slug}`} className={`product-art product-art-${index % 4}`}>
        <img className={`art-image${posterProduct ? ' art-image-poster' : ''}`} src={artworkFor(p, index)} alt={p.name} loading={index < 4 ? 'eager' : 'lazy'} />
      </a>
      <div className="product-body">
        <div className="product-meta">
          <span>{p.collection?.name || 'PRIVATE ARCHIVE'}</span>
          <span className="product-lot-tag">{`LOT ${String(index + 1).padStart(2, '0')} · ED. ${totalEd}`}</span>
        </div>
        <h3><a href={`#/product/${p.slug}`}>{p.name}</a></h3>
        {!referenceProduct && p.description && <p className="product-desc">{p.description}</p>}
        <div className="product-footer">
          <div className="product-purchase">
            <strong>{money(p.price, p.currency)}</strong>
            <button disabled={busy || !stockFresh || (stock ? avail <= 0 : true)} onClick={() => addToCart(p)}>
              {!stockFresh ? 'ĐANG XÁC MINH' : !stock ? 'CHƯA MỞ' : avail <= 0 ? 'ĐÃ HẾT' : 'SỞ HỮU ↗'}
            </button>
          </div>
          <div className="rarity-meter">
            <div className="rarity-meter-row">
              <span className={soldOut ? 'is-soldout' : lowStock ? 'is-low' : undefined}>
                {!stockFresh ? 'Đang đồng bộ kho' : !stock ? 'Chưa phát hành' : avail <= 0 ? 'Đã hết ấn bản' : `Còn ${avail} / ${totalEd} ấn bản`}
              </span>
              {stockFresh && stock && <span>{pct}%</span>}
            </div>
            <div className="rarity-bar"><div className="rarity-bar-fill" style={{ width: `${stockFresh && stock ? pct : 0}%` }} /></div>
          </div>
        </div>
      </div>
    </article>
  }
  const empty = (text: string) => <div className="empty"><span>✧</span><p>{text}</p><a href="#/catalog">KHÁM PHÁ KHO LƯU TRỮ ↗</a></div>
  const heading = (over: string, title: string, desc?: string) => <div className="page-heading"><p className="eyebrow">{over}</p><h1>{title}</h1>{desc && <p>{desc}</p>}</div>
  const priceTotal = cart?.totals?.[0]
  const showVaultStatus = catalogRoute || ['home', 'admin/inventory'].includes(page) || page.startsWith('product/')
  return <div className="app-shell" data-theme={theme}>
    <div className="announcement">
      <div className="announcement-copy"><strong>PRIVATE VAULT OPEN</strong><span>— ẤN BẢN ĐÁNH SỐ ĐỘC BẢN · CHỨNG NHẬN XÁC THỰC CHÍNH HÃNG</span></div>
      {showVaultStatus ? (
        <button type="button" className="vault-live-pill" onClick={() => window.dispatchEvent(new Event('relic-stock-refresh'))} title="Nhấn để làm mới tồn kho ngay">
          <span className={`vault-live-dot${!stockFresh ? ' is-syncing' : ''}`} aria-hidden="true" />
          <span>{stockFresh && stockUpdated ? `VAULT LIVE · ${new Date(stockUpdated).toLocaleTimeString('vi-VN')}` : 'ĐANG ĐỒNG BỘ KHO'}</span>
          <span aria-hidden="true">↻</span>
        </button>
      ) : (
        <span className="vault-live-pill"><span className="vault-live-dot" aria-hidden="true" /><span>RELIC ARCHIVE 2026</span></span>
      )}
    </div>
    <header className="site-header">
      <a className="brand" href="#/home">
        <span className="brand-row">RELIC<span>✳</span></span>
        <small>PRIVATE COLLECTIBLE VAULT</small>
      </a>
      <nav aria-label="Điều hướng chính">
        <a href="#/home" className={navIsActive('home') ? 'is-active' : undefined} aria-current={navIsActive('home') ? 'page' : undefined}>Trang chủ</a>
        <ProductNav key={page} page={page} active={navIsActive('catalog')} collections={collections} />
        <a href="#/collections" className={navIsActive('collections') ? 'is-active' : undefined} aria-current={navIsActive('collections') ? 'page' : undefined}>Bộ sưu tập</a>
        <a href="#/drops" className={navIsActive('drops') ? 'is-active' : undefined} aria-current={navIsActive('drops') ? 'page' : undefined}>Đợt phát hành</a>
      </nav>
      <form className="header-search" role="search" onSubmit={submitSearch}>
        <label className="visually-hidden" htmlFor="header-product-search">Tìm sản phẩm</label>
        <input id="header-product-search" type="search" value={search} maxLength={100} onChange={event => setSearch(event.target.value)} placeholder="Tìm ấn bản, nghệ sĩ..." />
        <button type="submit" aria-label="Tìm kiếm">⌕</button>
      </form>
      <div className="header-actions">
        {auth && role(auth, 'CUSTOMER') && <span className="header-desktop-only"><NoticeLink key={auth.account.id} auth={auth}/></span>}
        <a className="header-desktop-only" href="#/orders">Đơn hàng</a>
        {merchant && <a className="header-desktop-only header-admin-link" href="#/admin">Quản trị</a>}
        <a className="header-cart-link" href="#/cart">Giỏ <b>{cart?.totalQuantity ?? 0}</b></a>
        <a className="header-desktop-only" href="#/account">{auth ? 'Tài khoản' : 'Đăng nhập'}</a>
        <button type="button" className="theme-toggle" aria-label={`Chuyển sang giao diện ${theme === 'dark' ? 'sáng' : 'tối'}`} aria-pressed={theme === 'light'} title={theme === 'dark' ? 'Bật giao diện sáng' : 'Bật giao diện tối'} onClick={() => setTheme(value => value === 'dark' ? 'light' : 'dark')}>
          <span aria-hidden="true">{theme === 'dark' ? '☼' : '☾'}</span><span className="theme-toggle-label">{theme === 'dark' ? 'Sáng' : 'Tối'}</span>
        </button>
        <button type="button" className="mobile-menu-btn" aria-label="Mở menu điều hướng" aria-expanded={mobileMenuOpen} onClick={() => setMobileMenuOpen(true)}>☰</button>
      </div>
    </header>
    {merchant && page.startsWith('admin') && (
      <nav className="admin-bar" aria-label="Điều hướng quản trị">
        <span className="admin-bar-label">{admin ? 'ADMIN' : 'MERCHANT'}</span>
        {[
          { p: 'admin', t: 'Tổng quan', show: merchant },
          { p: 'admin/products', t: 'Sản phẩm', show: merchant },
          { p: 'admin/inventory', t: 'Kho', show: merchant },
          { p: 'admin/orders', t: 'Đơn hàng', show: merchant },
          { p: 'admin/drops', t: 'Drops', show: merchant },
          { p: 'admin/analytics', t: 'Analytics', show: merchant },
          { p: 'admin/catalog-dashboard', t: 'Catalog', show: merchant },
          { p: 'admin/users', t: 'Người dùng', show: admin },
          { p: 'admin/reports', t: 'Báo cáo', show: admin },
          { p: 'admin/payments', t: 'Đối soát VNPay', show: admin },
        ].filter(i => i.show).map(i => (
          <a
            key={i.p}
            href={`#/${i.p}`}
            className={page === i.p || (i.p === 'admin' && page === 'admin/dashboard') ? 'admin-bar-link active' : 'admin-bar-link'}
          >
            {i.t}
          </a>
        ))}
        <a href="#/home" className="admin-bar-link admin-bar-exit">← Về web</a>
      </nav>
    )}
    {mobileMenuOpen && (
      <div className="mobile-drawer-backdrop" onClick={() => setMobileMenuOpen(false)}>
        <aside className="mobile-drawer" aria-label="Menu di động" onClick={e => e.stopPropagation()}>
          <div className="mobile-drawer-head">
            <span className="brand" style={{ fontSize: 22 }}><span className="brand-row">RELIC<span>✳</span></span></span>
            <button type="button" className="mobile-drawer-close" aria-label="Đóng menu" onClick={() => setMobileMenuOpen(false)}>×</button>
          </div>
          <form className="mobile-search" role="search" onSubmit={submitSearch}>
            <label className="visually-hidden" htmlFor="mobile-product-search">Tìm sản phẩm</label>
            <input id="mobile-product-search" type="search" value={search} maxLength={100} onChange={event => setSearch(event.target.value)} placeholder="Tìm ấn bản, nghệ sĩ..." />
            <button type="submit" aria-label="Tìm kiếm">⌕</button>
          </form>
          <div className="mobile-drawer-links">
            <a href="#/home" className={navIsActive('home') ? 'is-active' : undefined} onClick={() => setMobileMenuOpen(false)}>Trang chủ <span>↗</span></a>
            <a href="#/catalog" className={navIsActive('catalog') ? 'is-active' : undefined} onClick={() => setMobileMenuOpen(false)}>Kho lưu trữ <span>↗</span></a>
            <a href="#/collections" className={navIsActive('collections') ? 'is-active' : undefined} onClick={() => setMobileMenuOpen(false)}>Bộ sưu tập <span>↗</span></a>
            <a href="#/drops" className={navIsActive('drops') ? 'is-active' : undefined} onClick={() => setMobileMenuOpen(false)}>Đợt phát hành <span>↗</span></a>
            <div className="mobile-drawer-divider" />
            <a href="#/cart" onClick={() => setMobileMenuOpen(false)}>Giỏ sưu tầm ({cart?.totalQuantity ?? 0}) <span>↗</span></a>
            <a href="#/orders" onClick={() => setMobileMenuOpen(false)}>Đơn hàng <span>↗</span></a>
            {auth && role(auth, 'CUSTOMER') && <a href="#/notices" onClick={() => setMobileMenuOpen(false)}>Thông báo <span>↗</span></a>}
            {auth && role(auth, 'CUSTOMER') && <a href="#/certificates" onClick={() => setMobileMenuOpen(false)}>Chứng nhận <span>↗</span></a>}
            <a href="#/account" onClick={() => setMobileMenuOpen(false)}>{auth ? 'Tài khoản của tôi' : 'Đăng nhập / Đăng ký'} <span>↗</span></a>
          </div>
        </aside>
      </div>
    )}
    <main className="main-content">
      {expired && !auth && <div role="status" className="flash failure">Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại để tiếp tục.</div>}
      {googleConfigError && (page === 'login' || page === 'register' || page === 'account') && <p role="status" className="section narrow">Chưa tải được cấu hình Google. Có thể đăng nhập bằng mật khẩu hoặc làm mới trang.</p>}
      {message && <div role="status" className="flash success">{message}<button onClick={() => setMessage('')}>×</button></div>}
      {error && <div role="alert" className="flash failure">{error}<button onClick={() => setError('')}>×</button></div>}
      {page === 'home' && <>
        <section className="hero">
          <div className="hero-copy">
            <p className="eyebrow">CURATED · NUMBERED · AUTHENTICATED</p>
            <h1>Không chỉ là<br/><em>tuyệt phẩm.</em><br/>Là một di sản.</h1>
            <p className="hero-lead">Phòng lưu trữ những ấn bản nghệ thuật và vật phẩm sưu tầm cực hiếm — phát hành giới hạn, công khai tồn kho theo thời gian thực và cấp chứng chỉ xác thực độc bản.</p>
            <div className="hero-actions">
              <a className="primary-btn" href="#/catalog">VÀO KHO LƯU TRỮ <span>↗</span></a>
              <a className="hero-secondary-link" href="#/drops">Lịch phát hành giới hạn →</a>
            </div>
            <div className="hero-metrics">
              <div><span>KHO HIỆN CÓ</span><strong>{products.length || 18} Ấn bản</strong></div>
              <div><span>CHỨNG THỰC</span><strong>Serial PDF</strong></div>
              <div><span>PHÁT HÀNH</span><strong>Giới hạn</strong></div>
            </div>
          </div>
          <div className="hero-art">
            <div className="hero-art-top">
              <span className="hero-lot-badge">✦ FEATURED LOT 001</span>
              <span className="hero-lot-edition">{featuredProduct ? `EDITION OF ${featuredProduct.editionSize ?? 12}` : 'ARCHIVE 2026'}</span>
            </div>
            <div className="hero-showcase-frame">
              <a className={`hero-showcase-mat${featuredProduct?.collection?.slug === 'poster-editions' ? ' is-poster' : ''}`} href={featuredProduct ? `#/product/${featuredProduct.slug}` : '#/catalog'}>
                <img src={featuredProduct ? artworkFor(featuredProduct, 0) : hero} alt={featuredProduct?.name ?? 'Bộ sưu tập RELIC'} />
              </a>
            </div>
            <div className="hero-art-caption">
              <div>
                <small>{featuredProduct?.collection?.name || 'PRIVATE VAULT'}</small>
                <strong>{featuredProduct?.name || 'The Collector’s Archive'}</strong>
              </div>
              {featuredProduct && (
                <div className="hero-art-price">
                  <span>{money(featuredProduct.price, featuredProduct.currency)}</span>
                  <a href={`#/product/${featuredProduct.slug}`}>{featuredStock ? `CÒN ${featuredStock.available} BẢN · XEM HỒ SƠ ↗` : 'XEM HỒ SƠ ↗'}</a>
                </div>
              )}
            </div>
          </div>
        </section>
        <div className="ticker">
          <span>✦ SỐ LƯỢNG CÔNG KHAI</span>
          <span>✦ ẤN BẢN ĐÁNH SỐ ĐỘC BẢN</span>
          <span>✦ CHỨNG CHỈ COA KÈM SERIAL</span>
          <span>✦ NIÊM PHONG CHUẨN LƯU TRỮ</span>
        </div>
        <section className="section collection-shortcuts" aria-labelledby="home-collections-heading">
          <div className="section-title">
            <div><p className="eyebrow">ARCHIVE / BROWSE</p><h2 id="home-collections-heading">Khám phá theo bộ sưu tập.</h2></div>
            <a href="#/collections">TẤT CẢ BỘ SƯU TẬP →</a>
          </div>
          <div className="collection-shortcut-grid">
            {collections.slice(0, 6).map((collection, index) => <a className="collection-shortcut" href={`#/catalog/${collection.slug}`} key={collection.slug}>
              <span>ARCHIVE / {String(index + 1).padStart(2, '0')}</span><strong>{collection.name}</strong><b aria-hidden="true">↗</b>
            </a>)}
            {collections.length === 0 && <a className="collection-shortcut collection-shortcut-all" href="#/collections"><span>CURATED ARCHIVE</span><strong>Duyệt bộ sưu tập RELIC</strong><b aria-hidden="true">↗</b></a>}
          </div>
        </section>
        <PromotionSection/>
        <section className="section">
          <div className="section-title">
            <div><p className="eyebrow">01 / SELECTED LOTS</p><h2>Tuyển chọn từ Kho lưu trữ.</h2></div>
            <a href="#/catalog">XEM TOÀN BỘ KHO →</a>
          </div>
          <div className="product-grid">{products.slice(0, 4).map(card)}</div>
        </section>
        <TrendingPanel/>
        <CollectorAssistantPanel key={auth?.account.id ?? 'guest'} auth={auth}/>
        <section className="editorial">
          <span className="oversized-mark" aria-hidden="true">✳</span>
          <div>
            <p className="eyebrow">THE RELIC MANIFESTO</p>
            <h2>Một bộ sưu tập.<br/>Số lượng hữu hạn.<br/><em>Giá trị vĩnh cửu.</em></h2>
            <p>RELIC được sinh ra dành cho những nhà sưu tầm thực thụ — nơi mỗi ấn bản đều được định danh rõ ràng, minh bạch số lượng phát hành và đi kèm chứng nhận xác thực độc bản theo từng serial.</p>
            <a href="#/drops">KHÁM PHÁ LỊCH PHÁT HÀNH GIỚI HẠN ↗</a>
          </div>
        </section>
      </>}
      {catalogRoute && <section className="section">{shopRoute ? heading('THE EDITION VAULT', 'Kho lưu trữ vật phẩm.', 'Toàn bộ ấn bản nghệ thuật và đồ sưu tầm giới hạn hiện đang mở tại RELIC.') : heading('CURATED COLLECTION', collections.find(c => c.slug === collectionSlug)?.name || 'Bộ sưu tập')}
        <div className="catalog-toolbar"><input aria-label="Tìm sản phẩm" placeholder="Tìm tên tác phẩm, nghệ sĩ, chủ đề..." value={search} maxLength={100} onChange={e => {setSearch(e.target.value);setCatalogPage(0)}}/><span>{displayedCatalog?.data?.totalItems ?? '—'} ẤN BẢN</span></div>
        {collections.length > 0 && (
          <div className="catalog-filters" role="navigation" aria-label="Lọc theo bộ sưu tập">
            <a href="#/catalog" className={`catalog-filter-pill${!collectionSlug ? ' is-active' : ''}`}>Tất cả</a>
            {collections.map(c => (
              <a key={c.slug} href={`#/catalog/${c.slug}`} className={`catalog-filter-pill${collectionSlug === c.slug ? ' is-active' : ''}`}>{c.name}</a>
            ))}
          </div>
        )}
        {!displayedCatalog ? <p role="status" className="subnote">Đang mở kho lưu trữ…</p> : displayedCatalog.error ? <p role="alert">Không tải được Catalog. <button className="text-btn" onClick={() => setCatalogRevision(r=>r+1)}>Thử lại ↻</button></p> : <><div className="product-grid">{visible.map(card)}</div>{!visible.length && empty('Không tìm thấy ấn bản phù hợp.')}<div className="admin-actions"><button className="secondary-btn" disabled={catalogPage===0} onClick={()=>setCatalogPage(p=>p-1)}>← Trước</button><span className="subnote">Trang {displayedCatalog.data?.totalPages ? catalogPage+1 : 0} / {displayedCatalog.data?.totalPages ?? 0}</span><button className="secondary-btn" disabled={displayedCatalog.data?.last !== false} onClick={()=>setCatalogPage(p=>p+1)}>Sau →</button></div></>}
      </section>}
      {page === 'collections' && <section className="section">{heading('THE RELIC ARCHIVES', 'Những bộ sưu tập.', 'Mỗi bộ sưu tập là một chương nghệ thuật được tuyển chọn và lưu trữ riêng biệt.')}{collections.map((c, i) => <a className={`collection-banner collection-${i % 3}`} style={{ backgroundImage: `linear-gradient(95deg, rgba(9, 9, 11, 0.94) 0%, rgba(9, 9, 11, 0.68) 52%, rgba(9, 9, 11, 0.18) 100%), url(${artworkForCollection(c.slug, i, products)})` }} href={`#/collection/${c.slug}`} key={c.slug}><span>ARCHIVE / 0{i + 1}</span><h2>{c.name}</h2><p>{c.description}</p><strong>KHÁM PHÁ ↗</strong></a>)}</section>}
      {page === 'drops' && <section className="section">{heading('LIMITED / NUMBERED', 'Đợt phát hành giới hạn.', 'Lịch mở bán chính thức, quy mô phát hành và số lượng ấn bản còn lại theo thời gian thực.')}<div className="drop-grid">{drops.length > 0 ? drops.map((d, i) => <div className="drop-row" key={d.id}><span className="drop-num">0{i + 1}</span><div><h3>{d.name}</h3><span>EDITION OF {d.editionSize} · GIỚI HẠN {d.perAccountLimit} BẢN / TÀI KHOẢN</span><p className="drop-desc">{d.description}</p><small className="subnote">{d.status === 'LIVE' ? '● ĐANG MỞ BÁN TRỰC TIẾP' : d.status === 'SCHEDULED' ? `MỞ BÁN LÚC: ${new Date(d.opensAt).toLocaleString('vi-VN')}` : 'ĐÃ KẾT THÚC'}</small></div><strong className={`drop-status-pill${d.status === 'LIVE' ? ' is-live' : ''}`}>{d.status}</strong></div>) : products.filter(p => p.limitedEdition).map((p, i) => <div className="drop-row" key={p.id}><span className="drop-num">0{i + 1}</span><div><h3><a href={`#/product/${p.slug}`}>{p.name}</a></h3><span>EDITION OF {p.editionSize ?? 12} · NUMBERED ARCHIVE</span></div><strong className={`drop-status-pill${stocks[p.id]?.available ? ' is-live' : ''}`}>{stocks[p.id] ? `CÒN ${stocks[p.id].available} BẢN` : 'CHƯA MỞ'}</strong><a href={`#/product/${p.slug}`} aria-label={`Xem ${p.name}`}>↗</a></div>)}</div></section>}
      {detailSlug && !activeProduct && <section className="section">{detail?.product === null ? empty('Không tìm thấy ấn bản hoặc không tải được hồ sơ.') : <p role="status" className="subnote">Đang mở hồ sơ ấn bản…</p>}</section>}
      {activeProduct && <section className="section">
        <a className="detail-back" href="#/catalog">← QUAY LẠI KHO LƯU TRỮ</a>
        <div className="detail-layout">
          <ProductDetailGallery key={activeProduct.id} name={activeProduct.name} images={galleryFor(activeProduct, Math.max(0, products.findIndex(p => p.id === activeProduct.id)))} poster={activeProduct.collection?.slug === 'poster-editions'} showArtifactBadge={!activeReferenceProduct} />
          <div className="detail-copy">
            <p className="eyebrow">{activeProduct.collection?.name || 'COLLECTIBLE'} · {activeReferenceProduct ? 'CURATED EDITION' : 'LIMITED EDITION'}</p>
            <h2>{activeProduct.name}</h2>
            {!activeReferenceProduct && activeProduct.description && <p>{activeProduct.description}</p>}
            {activeProduct.story && (
              <div className="product-story">
                <p className="eyebrow">CÂU CHUYỆN &amp; NGUỒN GỐC</p>
                <p>{activeProduct.story}</p>
              </div>
            )}
            <div className="detail-stats">
              <div><span>TỔNG PHÁT HÀNH</span><b>{activeProduct.editionSize ?? 12} ấn bản</b></div>
              <div><span>KHẢ DỤNG HIỆN TẠI</span><b>{stockFresh ? (activeStock ? `${activeStock.available} bản` : 'Chưa mở') : 'Đang đồng bộ'}</b></div>
              <div><span>CHỨNG THỰC</span><b>Serial Độc bản</b></div>
              <div><span>BẢO QUẢN</span><b>Niêm phong Vault</b></div>
            </div>
            {activeProduct.attributes && activeProduct.attributes.length > 0 && (
              <div className="detail-specs">
                <p className="eyebrow">THÔNG SỐ &amp; CHI TIẾT ẤN BẢN</p>
                <dl className="detail-specs-list">
                  {activeProduct.attributes.map(attr => (
                    <div className="detail-spec-row" key={attr.id || `${attr.key}-${attr.sortOrder}`}>
                      <dt>{attr.key}</dt>
                      <dd>{attr.value}</dd>
                    </div>
                  ))}
                </dl>
              </div>
            )}
            <div className="detail-price-box">
              <div className="detail-price">
                <div>
                  <span className="detail-price-label">GIÁ SỞ HỮU CHÍNH THỨC</span>
                  <strong>{money(activeProduct.price, activeProduct.currency)}</strong>
                </div>
                <button className="primary-btn" disabled={!stockFresh || !activeStock?.available || busy} onClick={() => addToCart(activeProduct)}>
                  {!stockFresh ? 'ĐANG XÁC MINH' : !activeStock?.available ? 'ĐÃ HẾT ẤN BẢN' : 'SỞ HỮU NGAY ↗'}
                </button>
              </div>
            </div>
            <ul className="provenance-list">
              <li><span>✦</span><div><strong>Bảo chứng nguồn gốc (Certificate of Authenticity):</strong> Tự động cấp chứng nhận PDF kèm mã serial xác thực công khai ngay khi đơn hàng được xác nhận.</div></li>
              <li><span>✦</span><div><strong>Giữ chỗ độc quyền 15 phút:</strong> Tồn kho được khóa riêng cho bạn ngay khi khởi tạo đơn hàng để tránh tranh chấp ấn bản hiếm.</div></li>
              <li><span>✦</span><div><strong>Đóng gói chuẩn bảo tàng:</strong> Chống sốc đa lớp, bảo vệ góc tranh và niêm phong nguyên trạng từ phòng lưu trữ RELIC.</div></li>
            </ul>
          </div>
        </div>
      </section>}
      {page === 'cart' && <section className="section narrow">
        {heading('YOUR SELECTION', 'Giỏ hàng.', 'Kiểm tra vật phẩm trước khi đặt mua.')}
        {!cart?.items.length ? empty('Giỏ hàng của bạn hiện đang trống.') : (
          <div className="panel">
            {!auth && <p className="subnote">Bạn có thể thêm sản phẩm vào giỏ mà không cần đăng nhập. Đăng nhập chỉ cần khi tiếp tục đặt hàng.</p>}
            {cart.items.map(item => <div className="line-item cart-line-item" key={item.productId}>
              <div className="cart-item-info"><h3>{item.name}</h3><small>{money(item.lineTotal, item.currency)}</small></div>
              <div className="quantity">
                <button disabled={busy} onClick={() => changeQuantity(item.productId, item.quantity - 1)} aria-label={`Giảm số lượng ${item.name}`}>−</button>
                <span>{item.quantity}</span>
                <button disabled={busy} onClick={() => changeQuantity(item.productId, item.quantity + 1)} aria-label={`Tăng số lượng ${item.name}`}>+</button>
              </div>
              <button className="text-btn" onClick={() => changeQuantity(item.productId, 0)}>XÓA</button>
            </div>)}
            <div className="cart-total"><span>TẠM TÍNH</span><strong>{priceTotal ? money(priceTotal.amount, priceTotal.currency) : '—'}</strong></div>
            <div style={{ display: 'flex', gap: '0.75rem', marginTop: '1rem' }}>
              <button className="secondary-btn" disabled={busy} onClick={clearCart}>LÀM TRỐNG GIỎ</button>
              <button className="primary-btn full" disabled={busy} onClick={checkout}>TIẾP TỤC ĐẶT HÀNG →</button>
            </div>
          </div>
        )}
      </section>}
      {page === 'checkout' && <section className="section narrow checkout-page">
        {heading('03 / PAYMENT', 'Hoàn tất thanh toán.', 'Đơn hàng đã được tạo và đang giữ chỗ trong 15 phút. Chọn VNPay hoặc quét mã VietQR.')}
        {!orderId ? empty('Chưa có đơn hàng cần thanh toán.') : <>
          <div className="payment-steps" aria-label="Tiến trình đặt hàng">
            <div className="payment-step complete"><span>01</span><div><strong>GIỎ HÀNG</strong><small>Đã xác nhận</small></div></div>
            <div className="payment-step complete"><span>02</span><div><strong>ĐƠN HÀNG</strong><small>Tạo thành công</small></div></div>
            <div className="payment-step active" aria-current="step"><span>03</span><div><strong>THANH TOÁN</strong><small>Chờ thanh toán</small></div></div>
          </div>
          <div className="checkout-method-switch" role="group" aria-label="Chọn phương thức thanh toán">
            <button type="button" className={checkoutMethod === 'VIETQR' ? 'active' : ''} onClick={() => setCheckoutMethod('VIETQR')} disabled={!!currentPayment && currentPayment.status !== 'FAILED'}>Chuyển khoản VietQR</button>
            <button type="button" className={checkoutMethod === 'VNPAY' ? 'active' : ''} onClick={() => setCheckoutMethod('VNPAY')}>VNPay Sandbox</button>
          </div>
        <p className="checkout-method-note">Chỉ thanh toán bằng một phương thức để tránh chuyển tiền trùng. Với luồng VietQR demo, hãy quét mã rồi xác nhận bên dưới sau khi đã chuyển khoản.</p>
          {checkoutMethod === 'VIETQR' ? <VietQrPaymentPanel
            base={base}
            auth={auth}
            orderId={orderId}
            amount={checkoutOrder?.subtotal}
            currency={checkoutOrder?.currency}
            canPay={!!auth && checkoutOrder?.status === 'PENDING_CONFIRMATION' && (!currentPayment || currentPayment.status === 'FAILED')}
            isConfirmed={checkoutOrder?.status === 'CONFIRMED'}
            onConfirmed={async () => {
              if (!auth) return
              await reloadPrivate(auth)
              setMessage('Đã xác nhận thanh toán VietQR. Đơn hàng đã được xác nhận trong bản demo.')
              window.dispatchEvent(new Event('relic-stock-refresh'))
            }}
          /> : <div className="payment-layout">
            <div className="panel payment-panel">
              <div className="payment-panel-head"><div><p className="eyebrow">THANH TOÁN AN TOÀN</p><h2>Thanh toán qua VNPay</h2></div><span className="payment-status-badge pending">CHỜ THANH TOÁN</span></div>
              <div className="payment-order-ref"><div><span>MÃ ĐƠN HÀNG</span><code>{orderId}</code></div><button className="secondary-btn" onClick={() => void copyOrderId()}>{copiedOrder ? 'ĐÃ SAO CHÉP' : 'SAO CHÉP'}</button></div>
              <div className="payment-total"><span>TỔNG THANH TOÁN</span><strong>{checkoutOrder ? money(checkoutOrder.subtotal, checkoutOrder.currency) : 'Đang tải…'}</strong></div>
              <p className="payment-description">Bạn sẽ được chuyển đến cổng VNPay Sandbox để nhập thông tin thanh toán. Chỉ IPN hoặc kết quả đối soát QueryDR đã xác thực mới cập nhật đơn hàng và tồn kho.</p>
              {paymentConfigured === false && <p role="alert" className="subnote">VNPay chưa được cấu hình trên máy chủ. Đơn chưa bắt đầu thanh toán; có thể hủy hoặc thử lại sau.</p>}
              {currentPayment && <p className="subnote">Đơn đã tạo giao dịch VNPay. <a href="#/payment">Kiểm tra trạng thái →</a></p>}
              <button className="primary-btn full payment-submit" disabled={busy || paymentConfigured !== true || !auth || !!currentPayment || checkoutOrder?.status !== 'PENDING_CONFIRMATION'} onClick={() => beginPayment()}><span>TIẾP TỤC ĐẾN VNPAY</span><span>↗</span></button>
              <div className="payment-trust"><span>✓</span><p>Giao dịch thử nghiệm · Tiền tệ VND · Thời hạn thanh toán 15 phút</p></div>
            </div>
            <aside className="payment-aside"><p className="eyebrow">TRƯỚC KHI THANH TOÁN</p><h3>Một bước cuối.</h3><ul><li>Kiểm tra tổng tiền và mã đơn hàng.</li><li>Không đóng cửa sổ khi VNPay đang xử lý.</li><li>Quay lại RELIC để xem trạng thái xác nhận.</li></ul><a href="#/orders">XEM ĐƠN HÀNG CỦA TÔI →</a></aside>
          </div>}
        </>}
      </section>}
      {page === 'payment' && <section className="section narrow payment-page">
        {heading('PAYMENT / STATUS', 'Trạng thái thanh toán.', 'Kết quả chính thức dựa trên IPN hoặc QueryDR đã xác thực, không phải chuyển hướng trình duyệt.')}
        {!auth ? <div className="panel"><p>Vui lòng đăng nhập tài khoản đã đặt hàng để xem trạng thái.</p><a className="primary-btn" href="#/login">ĐĂNG NHẬP →</a></div> : <div className={`payment-status-card ${paymentMeta.tone}`}>
          <div className="payment-status-icon" aria-hidden="true">{paymentMeta.icon}</div>
          <div className="payment-status-copy"><p className="eyebrow">ĐƠN HÀNG CỦA BẠN</p><h2>{paymentMeta.label}</h2><p>{paymentMeta.description}</p></div>
          <div className="payment-status-details"><div><span>MÃ ĐƠN HÀNG</span><code>{returnRef ? 'Đang xác minh giao dịch' : orderId || 'Không tìm thấy'}</code></div><div><span>MÃ THAM CHIẾU</span><code>{currentPayment?.txnRef || returnRef || 'Đang chờ tạo'}</code></div><div><span>SỐ TIỀN</span><strong>{currentPayment ? money(currentPayment.amountVnd, 'VND') : '—'}</strong></div><div><span>PHẢN HỒI VNPay</span><strong>{currentPayment?.responseCode || 'Đang đối soát'}</strong></div></div>
          {returnError && <p role="alert">{returnError}</p>}
          {paymentReturn && <div className={`payment-return-note ${paymentReturn === 'verified' ? 'verified' : 'unverified'}`}>{paymentReturn === 'verified' ? 'Trình duyệt đã quay về từ VNPay. Đang kiểm tra kết quả trên máy chủ…' : 'Chuyển hướng từ VNPay chưa xác thực. Trạng thái đơn hàng vẫn dựa trên xác nhận từ máy chủ VNPay.'}</div>}
          <div className="payment-status-actions"><button className="primary-btn" onClick={refreshPayment} disabled={busy}>KIỂM TRA TRẠNG THÁI ↻</button><a className="secondary-btn" href="#/orders">XEM ĐƠN HÀNG</a></div>
        </div>}
      </section>}
      {page === 'orders' && <section className="section narrow">{heading('MEMBER / ORDERS', 'Đơn hàng của tôi.')}{!auth ? empty('Đăng nhập để xem đơn hàng.') : !orders.length ? empty('Bạn chưa có đơn hàng.') : <div className="panel">{orders.map(o => <div className="line-item" key={o.orderId}><div><h3><a href={`#/order/${o.orderId}`}>#{o.orderId.slice(0, 8).toUpperCase()}</a></h3><small>{o.status}</small></div><strong>{money(o.subtotal, o.currency)}</strong><a href={`#/order/${o.orderId}`}>CHI TIẾT ↗</a></div>)}</div>}</section>}
      {orderDetail && <section className="section narrow">{heading('ORDER / DETAIL', 'Chi tiết đơn hàng.') }<div className="panel"><div className="mono-id">{orderDetail.orderId}</div><h3>Trạng thái: {orderDetail.status}</h3>{orderDetail.items?.map((i, n) => <div className="line-item" key={n}><span>{i.name} × {i.quantity}</span><strong>{money(i.lineTotal, orderDetail.currency)}</strong></div>)}<div className="cart-total"><span>TỔNG CỘNG</span><strong>{money(orderDetail.subtotal, orderDetail.currency)}</strong></div>{orderDetail.status === 'PENDING_CONFIRMATION' && <><div className="order-actions"><button className="secondary-btn order-action cancel-order" disabled={busy} onClick={() => cancelOrder(orderDetail.orderId)}>HỦY ĐƠN HÀNG</button><button className="primary-btn order-action" disabled={busy} onClick={() => continueCheckout(orderDetail.orderId)}>TIẾP TỤC THANH TOÁN ↗</button></div><p className="subnote order-action-note">Đơn hàng đang được giữ trong thời gian giới hạn. Bạn có thể hủy để trả lại số lượng hoặc tiếp tục sang VNPay.</p></>}</div></section>}
      {(page === 'login' || page === 'register') && <section className="section narrow">{heading('MEMBER / ACCESS', page === 'login' ? 'Đăng nhập RELIC.' : 'Tạo tài khoản.') }<div className="panel"><form className="auth-form" onSubmit={e => passwordAuth(page === 'register' ? 'register' : 'login', e)}><label>Email<input type="email" required value={email} onChange={e => setEmail(e.target.value)} placeholder="ban@example.com"/></label><label>Mật khẩu<input type="password" required minLength={8} value={password} onChange={e => setPassword(e.target.value)}/></label><button className="primary-btn full" disabled={busy}>{page === 'login' ? 'ĐĂNG NHẬP →' : 'ĐĂNG KÝ →'}</button></form><div className="auth-divider">HOẶC</div><GoogleLoginButton clientId={googleClientId} onCredential={signInGoogle} isLinking={!!auth}/><p className="subnote">{page === 'login' ? <a href="#/register">Chưa có tài khoản? Đăng ký →</a> : <a href="#/login">Đã có tài khoản? Đăng nhập →</a>}</p></div></section>}
      {page === 'account' && <section className="section narrow">{heading('MY RELIC / PROFILE', 'Tài khoản của tôi.')}{auth ? <div className="panel"><p className="eyebrow">THÀNH VIÊN RELIC</p><h2>{auth.account.email}</h2><p>Vai trò: {auth.account.roles.join(' / ')}</p><p>Trạng thái: {auth.account.status}</p><div className="account-actions"><a href="#/orders">ĐƠN HÀNG →</a>{role(auth, 'CUSTOMER') && <><a href="#/notices">THÔNG BÁO →</a><a href="#/certificates">CHỨNG NHẬN →</a></>}{admin && <><a href="#/admin/reports">BÁO CÁO PDF →</a><a href="#/admin/payments">ĐỐI SOÁT VNPAY →</a></>}{merchant && <><a href="#/admin">KHU QUẢN TRỊ →</a><a href="#/admin/drops">QUẢN LÝ DROP →</a><a href="#/admin/catalog-dashboard">CATALOG DASHBOARD →</a><a href="#/admin/analytics">ANALYTICS →</a></>}<button className="text-btn" onClick={() => { clearSession(); setAuth(null); navigate('home') }}>ĐĂNG XUẤT</button></div></div> : <div className="panel"><p>Đăng nhập để quản lý bộ sưu tập và đơn hàng.</p><a href="#/login" className="primary-btn">ĐĂNG NHẬP →</a></div>}</section>}
      {page === 'notices' && <section className="section narrow">{heading('MY RELIC / NOTICE', 'Thông báo của tôi.')}{auth && role(auth, 'CUSTOMER') ? <NoticePanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu đăng nhập tài khoản khách hàng.')}</section>}
      {page === 'certificates' && <section className="section narrow">{heading('MY RELIC / CERTIFICATES', 'Chứng nhận sưu tầm.')}{auth && role(auth, 'CUSTOMER') ? <CertificatePanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu đăng nhập tài khoản khách hàng.')}</section>}
      {(page === 'admin' || page === 'admin/dashboard') && <section className="section">{heading('BACK OFFICE / OVERVIEW', 'Tổng quan quản trị.', 'Theo dõi doanh thu đã xác nhận, trạng thái đơn hàng, tồn kho sắp hết và giao dịch cần đối soát.')}{merchant && auth ? <AdminDashboardPanel key={auth.account.id} base={base} auth={auth} isAdmin={admin}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/payments' && <section className="section">{heading('BACK OFFICE / PAYMENTS', 'Đối soát VNPay.')}{admin && auth ? <PendingPayments auth={auth}/> : empty('Yêu cầu quyền Admin.')}</section>}
      {page === 'admin/analytics' && <section className="section">{heading('BACK OFFICE / KAFKA', 'Analytics & Trending.')}{merchant && auth ? <AdminAnalyticsPanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/catalog-dashboard' && <section className="section">{heading('BACK OFFICE / GRAPHQL', 'Tổng quan Catalog.')}{merchant && auth ? <AdminCatalogGraphqlPanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/reports' && <section className="section">{heading('BACK OFFICE / REPORTS', 'Báo cáo PDF.')}{admin && auth ? <AdminReportsPanel auth={auth} drops={drops}/> : empty('Chỉ Admin được xuất báo cáo.')}</section>}
      {page === 'admin/drops' && <section className="section">{heading('BACK OFFICE / DROPS', 'Quản lý đợt mở bán.')}{merchant && auth ? <AdminDropPanel auth={auth} products={adminProducts} drops={drops} onCreated={reloadCatalog}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/orders' && <section className="section">{heading('BACK OFFICE / ORDERS', 'Quản lý đơn hàng.', 'Lọc theo trạng thái, xem chi tiết vật phẩm, người mua, timeline và thông tin thanh toán.')}{!merchant || !auth ? empty('Yêu cầu quyền Merchant hoặc Admin.') : <AdminOrdersPanel base={base} auth={auth} busy={busy} run={run} onSuccess={setMessage}/>}</section>}
      {page === 'admin/users' && <section className="section">{heading('BACK OFFICE / USERS', 'Quản lý người dùng.', 'Tìm kiếm, lọc theo vai trò/trạng thái, phân quyền Merchant 2 chiều và khóa/mở tài khoản.')}{!admin || !auth ? empty('Chỉ Admin được quản lý người dùng.') : <AdminUsersPanel base={base} auth={auth} busy={busy} run={run} onSuccess={setMessage}/>}</section>}
      {page === 'admin/inventory' && <section className="section">{heading('BACK OFFICE / INVENTORY', 'Kho hàng giới hạn.', 'Theo dõi tồn thực (on_hand), giữ chỗ (reserved), khả dụng (available) và nhập thêm hàng.')}{!merchant || !auth ? empty('Yêu cầu quyền Merchant hoặc Admin.') : <AdminInventoryPanel base={base} auth={auth} products={adminProducts} stocks={stocks} stockFresh={stockFresh} busy={busy} run={run} onSuccess={setMessage} onRefreshCatalog={reloadCatalog}/>}</section>}
      {page === 'admin/products' && <section className="section">{heading('BACK OFFICE / CATALOG', 'Quản lý sản phẩm.', 'Tạo mới, chỉnh sửa thông tin, lưu trữ và kích hoạt lại ấn bản 2 chiều.')}{!merchant || !auth ? empty('Yêu cầu quyền Merchant hoặc Admin.') : <AdminProductsPanel base={base} auth={auth} products={adminProducts} collections={collections} busy={busy} run={run} onSuccess={setMessage} onRefresh={async () => { await refreshAdminData(auth); await reloadCatalog() }}/>}</section>}
      {!['home', 'catalog', 'collections', 'drops', 'cart', 'checkout', 'payment', 'orders', 'login', 'register', 'account', 'notices', 'certificates', 'admin', 'admin/dashboard', 'admin/catalog-dashboard', 'admin/analytics', 'admin/reports', 'admin/payments', 'admin/drops', 'admin/orders', 'admin/users', 'admin/inventory', 'admin/products'].includes(page) && !page.startsWith('product/') && !catalogRoute && !page.startsWith('order/') && <section className="section">{heading('404 / ARCHIVE', 'Không tìm thấy trang.')}{empty('Đường dẫn này không tồn tại trong RELIC.')}</section>}
    </main>
    <footer className="site-footer">
      <a className="footer-brand" href="#/home"><span className="brand-row">RELIC<span>✳</span></span></a>
      <p>PRIVATE COLLECTIBLE VAULT · NUMBERED EDITIONS</p>
      <div className="site-footer-links">
        <a href="#/catalog">Kho lưu trữ</a>
        <a href="#/collections">Bộ sưu tập</a>
        <a href="#/drops">Đợt phát hành</a>
        <a href="#/account">Tài khoản</a>
        {merchant && <a href="#/admin">Admin Dashboard</a>}
        {merchant && <a href="#/admin/catalog-dashboard">Catalog Dashboard</a>}
        {merchant && <a href="#/admin/analytics">Analytics</a>}
        {merchant && <a href="#/admin/products">Admin Products</a>}
        {merchant && <a href="#/admin/drops">Drops Admin</a>}
        {merchant && <a href="#/admin/inventory">Inventory</a>}
        {merchant && <a href="#/admin/orders">Orders</a>}
        {admin && <a href="#/admin/users">Users</a>}
        {admin && <a href="#/admin/reports">Reports</a>}
      </div>
      <SupportContacts onOpenChat={() => window.dispatchEvent(new Event('relic-support-open'))}/>
      <small>
        <span>● ARCHIVE {health === 'UP' ? 'ONLINE' : health}</span>
        <span>© RELIC PRIVATE VAULT 2026</span>
      </small>
    </footer>
    <SupportWidget apiBaseUrl={base} auth={auth}/>
  </div>
}

function PendingPayments({auth}: {auth: AuthResult}) {
  type Row = {orderId: string; txnRef: string; amountVnd: number; createdAt: string; nextCheckAt: string | null}
  const [rows, setRows] = useState<Row[]>([])
  const [page, setPage] = useState(0)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [revision, setRevision] = useState(0)
  useEffect(() => {
    let live = true
    void protectedApi<Row[]>(base, `payments/admin/pending?page=${page}`, auth).then(r => { if (live) { setRows(r); setError('') } }).catch(() => { if (live) setError('Không tải được giao dịch đang chờ.') }).finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [auth, page, revision])
  return <div className="panel"><p>Giao dịch chưa xác định kết quả. Chỉ IPN hoặc QueryDR đã xác thực được phép chốt giao dịch. Không tự nhả kho khi VNPay không tìm thấy giao dịch.</p>
    <button className="secondary-btn" disabled={loading} onClick={() => {setLoading(true); setRevision(r=>r+1)}}>Làm mới ↻</button>
    {error && <p role="alert">{error}</p>}{loading ? <p>Đang tải…</p> : !rows.length ? <p>Không có giao dịch đang chờ.</p> : rows.map(r=><div key={r.txnRef} className="line-item"><div><b>{r.txnRef}</b><small>Đơn {r.orderId} · {new Date(r.createdAt).toLocaleString('vi-VN')}</small><small>QueryDR tiếp theo sớm nhất: {r.nextCheckAt ? new Date(r.nextCheckAt).toLocaleString('vi-VN') : 'Chưa truy vấn'}</small></div><strong>{money(r.amountVnd)}</strong></div>)}
    <div className="admin-actions"><button disabled={loading || page===0} onClick={()=>{setLoading(true);setPage(p=>p-1)}}>Trước</button><span>Trang {page+1}</span><button disabled={loading || rows.length<50} onClick={()=>{setLoading(true);setPage(p=>p+1)}}>Sau</button></div></div>
}
function ProductDetailGallery({ name, images, poster, showArtifactBadge }: { name: string; images: string[]; poster: boolean; showArtifactBadge: boolean }) {
  const [selected, setSelected] = useState(0)
  const [zoomed, setZoomed] = useState(false)
  const [broken, setBroken] = useState<Record<string, boolean>>({})
  const safeSelected = selected < images.length ? selected : 0
  const currentSrc = images[safeSelected] ?? images[0]
  const isSpin = !!currentSrc && currentSrc.endsWith('.gif')
  const currentBroken = !currentSrc || !!broken[currentSrc]
  useEffect(() => {
    if (!zoomed) return
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setZoomed(false) }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [zoomed])
  return (
    <div className="detail-media">
      <div className={`detail-art${poster ? ' detail-art-poster' : ''}${isSpin ? ' detail-art-gif' : ''}`} onClick={() => !currentBroken && setZoomed(true)}>
        {currentBroken ? (
          <div className="art-placeholder" role="img" aria-label={name}>
            <span>◒ ✧ ◈</span>
            <small>RELIC ARCHIVE</small>
          </div>
        ) : (
          <img
            src={currentSrc}
            alt={`${name} — ảnh ${safeSelected + 1}/${images.length}`}
            onError={() => setBroken(prev => ({ ...prev, [currentSrc]: true }))}
          />
        )}
        {showArtifactBadge && <small>RELIC / LIMITED ARTIFACT</small>}
        {!currentBroken && <span className="detail-zoom-hint" aria-hidden="true">PHÓNG LỚN ⤢</span>}
        {images.length > 1 && (
          <>
            <button
              type="button"
              className="detail-nav detail-nav-prev"
              aria-label="Ảnh trước"
              onClick={e => { e.stopPropagation(); setSelected(i => (i - 1 + images.length) % images.length) }}
            >‹</button>
            <button
              type="button"
              className="detail-nav detail-nav-next"
              aria-label="Ảnh tiếp theo"
              onClick={e => { e.stopPropagation(); setSelected(i => (i + 1) % images.length) }}
            >›</button>
          </>
        )}
      </div>
      {zoomed && !currentBroken && createPortal(
        <div className="lightbox-backdrop" role="dialog" aria-modal="true" aria-label={`Phóng lớn ${name}`} onClick={() => setZoomed(false)}>
          <button type="button" className="lightbox-close" aria-label="Đóng ảnh phóng lớn" onClick={() => setZoomed(false)}>×</button>
          <img src={currentSrc} alt={name} onClick={e => e.stopPropagation()} />
        </div>,
        document.body
      )}
      {images.length > 1 && (
        <div className="detail-thumbs" role="group" aria-label={`Thư viện ảnh ${name}`}>
          {images.map((src, idx) => (
            <button
              key={`${src}-${idx}`}
              type="button"
              className={`detail-thumb${poster ? ' detail-thumb-poster' : ''}${idx === safeSelected ? ' is-selected' : ''}`}
              aria-label={`Xem ảnh ${idx + 1} của ${images.length}`}
              aria-pressed={idx === safeSelected}
              onClick={() => setSelected(idx)}
            >
              <img src={src} alt="" loading="lazy" />
              {src.endsWith('.gif') && <span className="detail-thumb-badge" aria-hidden="true">360°</span>}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}

export default App
