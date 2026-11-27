import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { fetchCatalog, type CatalogProduct, type CatalogCollection } from './api-catalog'
import { protectedApi, type CartView, type OrderView, type PaymentStart, type PaymentStatus } from './api-payment'
import GoogleLoginButton from './GoogleLoginButton'
import { NoticeLink, NoticePanel, CertificatePanel, AdminDropPanel } from './LimitedEditionPanels'
import { AdminCatalogGraphqlPanel } from './AdminCatalogGraphqlPanel'
import { AdminReportsPanel } from './AdminReportsPanel'
import { AdminAnalyticsPanel, TrendingPanel, useProductView } from './AnalyticsPanels'
import { CollectorAssistantPanel } from './CollectorAssistantPanel'
import { clearSession, postAuth, readSession, saveSession, type AccountView, type AuthResult } from './auth'
import hero from './assets/hero.png'
import './App.css'
import './payment.css'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
const googleClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID ?? ''
const money = (n: number, currency = 'VND') => new Intl.NumberFormat('vi-VN', { style: 'currency', currency, maximumFractionDigits: 0 }).format(n)
const navigate = (path: string) => { window.location.hash = '#/' + path.replace(/^\/+/, '') }
function getPage() { const hash = window.location.hash.replace(/^#\/?/, ''); return hash || 'home' }
const role = (auth: AuthResult | null, key: string) => !!auth?.account.roles.includes(key)
const paymentStatusMeta = (status?: string) => {
  switch (status) {
    case 'SUCCEEDED':
      return { tone: 'success', icon: '✓', label: 'Thanh toán thành công', description: 'VNPay đã xác nhận giao dịch. Đơn hàng đang được chuẩn bị.' }
    case 'FAILED':
      return { tone: 'failure', icon: '!', label: 'Thanh toán chưa hoàn tất', description: 'Giao dịch chưa được xác nhận. Bạn có thể kiểm tra lại hoặc quay về đơn hàng.' }
    default:
      return { tone: 'pending', icon: '…', label: 'Đang chờ thanh toán', description: 'Chúng tôi đang chờ VNPay gửi xác nhận IPN cho giao dịch này.' }
  }
}

type Stock = { productId: string; onHand: number; reserved: number; available: number }
type AdminProduct = { id: string; slug: string; name: string; status: string; editionSize: number }
type UserPage = { items: AccountView[]; totalItems: number }
type DetailedOrder = OrderView & { items: { productId: string; name: string; quantity: number; lineTotal: number }[]; createdAt: string }
type Drop = { id: string; slug: string; name: string; description: string; productId: string; editionSize: number; perAccountLimit: number; opensAt: string; closesAt: string; status: string }

async function publicJson<T>(path: string): Promise<T> {
  const response = await fetch(`${base}/api/v1/${path}`)
  if (!response.ok) throw new Error(`API ${response.status}`)
  return await response.json() as T
}

function App() {
  const [page, setPage] = useState(getPage)
  const [auth, setAuth] = useState<AuthResult | null>(readSession)
  const [products, setProducts] = useState<CatalogProduct[]>([])
  const [collections, setCollections] = useState<CatalogCollection[]>([])
  const [drops, setDrops] = useState<Drop[]>([])
  const [stocks, setStocks] = useState<Record<string, Stock>>({})
  const [cart, setCart] = useState<CartView | null>(null)
  const [orders, setOrders] = useState<DetailedOrder[]>([])
  const [payment, setPayment] = useState<PaymentStatus | null>(null)
  const [orderId, setOrderId] = useState(() => sessionStorage.getItem('relic-order') || '')
  const [users, setUsers] = useState<AccountView[]>([])
  const [adminProducts, setAdminProducts] = useState<AdminProduct[]>([])
  const [search, setSearch] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [formName, setFormName] = useState('')
  const [formSlug, setFormSlug] = useState('')
  const [formDescription, setFormDescription] = useState('')
  const [formPrice, setFormPrice] = useState('690000')
  const [formEdition, setFormEdition] = useState('50')
  const [formCollection, setFormCollection] = useState('print-editions')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [health, setHealth] = useState('...')
  const [copiedOrder, setCopiedOrder] = useState(false)
  const paymentReturn = useMemo(() => new URLSearchParams(window.location.search).get('vnpayReturn'), [])

  useEffect(() => {
    const listener = () => setPage(getPage())
    addEventListener('hashchange', listener)
    return () => removeEventListener('hashchange', listener)
  }, [])

  useEffect(() => {
    if (!page.startsWith('order/')) return
    const viewedOrderId = page.slice(6)
    if (viewedOrderId && viewedOrderId !== orderId) {
      setOrderId(viewedOrderId)
      sessionStorage.setItem('relic-order', viewedOrderId)
    }
  }, [page, orderId])

  const reloadCatalog = useCallback(async () => {
    const data = await fetchCatalog(base)
    setProducts(data.items)
    const list = await publicJson<CatalogCollection[]>('collections')
    const dropList = await publicJson<Drop[]>('drops').catch(() => [])
    setDrops(dropList)
    setCollections(list)
    const stockValues = await Promise.all(data.items.map(async p => {
      try { return [p.id, await publicJson<Stock>(`inventory/${p.id}`)] as const }
      catch { return null }
    }))
    setStocks(Object.fromEntries(stockValues.filter((v): v is NonNullable<typeof v> => v !== null)))
  }, [])

  useEffect(() => {
    void reloadCatalog().catch(e => setError(e instanceof Error ? e.message : 'Không tải được sản phẩm'))
    void publicJson<{ status: string }>('health').then(d => setHealth(d.status)).catch(() => setHealth('OFFLINE'))
  }, [reloadCatalog])

  const reloadPrivate = useCallback(async (current: AuthResult) => {
    const [cartData, orderData] = await Promise.all([
      protectedApi<CartView>(base, 'cart', current),
      protectedApi<DetailedOrder[]>(base, 'orders', current).catch(() => []),
    ])
    setCart(cartData); setOrders(orderData)
  }, [])

  useEffect(() => {
    if (!auth) { setCart(null); setOrders([]); setUsers([]); return }
    void reloadPrivate(auth).catch(() => {})
    if (role(auth, 'ADMIN')) {
      void protectedApi<UserPage>(base, 'admin/identity/users', auth).then(d => setUsers(d.items)).catch(() => {})
    }
    if (role(auth, 'ADMIN') || role(auth, 'MERCHANT')) {
      void protectedApi<AdminProduct[]>(base, 'admin/products', auth).then(setAdminProducts).catch(() => {})
    }
    if (orderId) void protectedApi<PaymentStatus>(base, `payments/orders/${orderId}`, auth).then(setPayment).catch(() => {})
  }, [auth, reloadPrivate, orderId])

  useEffect(() => {
    if (page !== 'payment' || !orderId || !auth) return
    if (payment?.status === 'SUCCEEDED' || payment?.status === 'FAILED') return
    const timer = setInterval(() => {
      void protectedApi<PaymentStatus>(base, `payments/orders/${orderId}`, auth)
        .then(res => {
          setPayment(res)
          if (res.status === 'SUCCEEDED' || res.status === 'FAILED') {
            void reloadPrivate(auth)
          }
        })
        .catch(() => {})
    }, 3000)
    return () => clearInterval(timer)
  }, [page, orderId, auth, payment?.status, reloadPrivate])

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
        saveSession(result); setAuth(result); setMessage('Đăng nhập Google thành công.')
        navigate('account')
      }
    })
  }, [auth])

  const passwordAuth = (mode: 'login' | 'register', event: FormEvent) => {
    event.preventDefault()
    void run(async () => {
      const result = await postAuth<AuthResult>(base, mode, { email, password })
      saveSession(result); setAuth(result); setPassword('')
      setMessage('Đăng nhập RELIC thành công.')
      navigate('account')
    })
  }

  const withAuth = async (fn: (current: AuthResult) => Promise<void>) => {
    if (!auth) { navigate('login'); setMessage('Hãy đăng nhập trước khi mua hàng.'); return }
    await run(() => fn(auth))
  }

  const addToCart = (product: CatalogProduct) => void withAuth(async current => {
    setCart(await protectedApi<CartView>(base, 'cart/items', current, 'POST', { productId: product.id, quantity: 1 }))
    setMessage(`Đã thêm ${product.name} vào giỏ.`)
  })
  const changeQuantity = (productId: string, quantity: number) => void withAuth(async current => {
    const path = `cart/items/${productId}`
    setCart(await protectedApi<CartView>(base, path, current, quantity <= 0 ? 'DELETE' : 'PUT', quantity <= 0 ? undefined : { quantity }))
  })
  const clearCart = () => void withAuth(async current => {
    setCart(await protectedApi<CartView>(base, 'cart', current, 'DELETE'))
    setMessage('Đã xóa toàn bộ giỏ hàng.')
  })
  const checkout = () => void withAuth(async current => {
    try {
      const order = await protectedApi<OrderView>(base, 'orders/checkout', current, 'POST')
      setOrderId(order.orderId); sessionStorage.setItem('relic-order', order.orderId)
      await reloadPrivate(current); navigate('checkout')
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
    }
  })
  const beginPayment = (targetOrderId = orderId) => void withAuth(async current => {
    if (!targetOrderId) throw new Error('Chưa có đơn hàng để thanh toán')
    let result: PaymentStart
    try {
      result = await protectedApi<PaymentStart>(base, `payments/vnpay/orders/${targetOrderId}`, current, 'POST')
    } catch (error) {
      if (error instanceof Error && error.message.includes('VNPAY_TMN_CODE')) {
        throw new Error('VNPay Sandbox chưa được cấu hình. Hãy thiết lập VNPAY_TMN_CODE và VNPAY_HASH_SECRET cho backend.')
      }
      throw error
    }
    const url = new URL(result.paymentUrl)
    if (url.origin !== 'https://sandbox.vnpayment.vn' || url.pathname !== '/paymentv2/vpcpay.html')
      throw new Error('VNPay URL không khớp miền Sandbox')
    window.location.assign(result.paymentUrl)
  })
  const refreshPayment = () => void withAuth(async current => {
    if (orderId) setPayment(await protectedApi<PaymentStatus>(base, `payments/orders/${orderId}`, current))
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
    await reloadPrivate(current); setMessage('Đơn hàng đã được hủy.')
  })
  const continueCheckout = (id: string) => {
    setOrderId(id)
    sessionStorage.setItem('relic-order', id)
    navigate('checkout')
  }
  const grantMerchant = (id: string) => void withAuth(async current => {
    await protectedApi(base, `admin/identity/users/${id}/merchant`, current, 'POST')
    const usersData = await protectedApi<UserPage>(base, 'admin/identity/users', current)
    setUsers(usersData.items); setMessage('Đã cấp quyền MERCHANT. Người dùng cần đăng nhập lại để làm mới JWT.')
  })
  const refreshAdmin = () => void withAuth(async current => {
    setAdminProducts(await protectedApi<AdminProduct[]>(base, 'admin/products', current))
  })
  const createProduct = (event: FormEvent) => {
    event.preventDefault()
    void withAuth(async current => {
      await protectedApi(base, 'admin/products', current, 'POST', {
        slug: formSlug, name: formName, description: formDescription,
        price: Number(formPrice), collectionSlug: formCollection, editionSize: Number(formEdition),
      })
      setMessage('Đã tạo sản phẩm. Hãy khởi tạo tồn kho trước khi mở bán.')
      await refreshAdminData(current); await reloadCatalog()
    })
  }
  const refreshAdminData = async (current: AuthResult) => {
    setAdminProducts(await protectedApi<AdminProduct[]>(base, 'admin/products', current))
  }
  const initStock = (id: string, editionSize: number) => void withAuth(async current => {
    await protectedApi(base, `admin/inventory/${id}/initialize`, current, 'POST', { onHand: editionSize })
    setMessage('Đã khởi tạo tồn kho bản giới hạn.'); await reloadCatalog()
  })
  const archiveProduct = (id: string) => void withAuth(async current => {
    await protectedApi(base, `admin/products/${id}`, current, 'DELETE')
    await refreshAdminData(current); await reloadCatalog()
  })
  const visible = useMemo(() => products.filter(p => `${p.name} ${p.description}`.toLowerCase().includes(search.toLowerCase())), [products, search])
  const detailSlug = page.startsWith('product/') ? page.slice(8) : ''
  const listedProduct = detailSlug ? products.find(p => p.slug === detailSlug) : undefined
  const [remoteDetail, setRemoteDetail] = useState<{ slug: string; product: CatalogProduct | null; stock?: Stock } | null>(null)
  // Trending có thể chứa sản phẩm ngoài 48 item đầu; đọc trực tiếp theo slug thay vì hiện trang trắng.
  useEffect(() => {
    if (!detailSlug || listedProduct) return
    let cancelled = false
    void publicJson<CatalogProduct>(`products/${encodeURIComponent(detailSlug)}`).then(async product => {
      const stock = await publicJson<Stock>(`inventory/${product.id}`).catch(() => undefined)
      if (!cancelled) setRemoteDetail({ slug: detailSlug, product, stock })
    }).catch(() => { if (!cancelled) setRemoteDetail({ slug: detailSlug, product: null }) })
    return () => { cancelled = true }
  }, [detailSlug, listedProduct])
  const detail = remoteDetail?.slug === detailSlug ? remoteDetail : null
  const activeProduct = listedProduct ?? detail?.product
  const activeStock = activeProduct ? stocks[activeProduct.id] ?? detail?.stock : undefined
  useProductView(activeProduct?.id, auth)
  const orderDetail = page.startsWith('order/') ? orders.find(o => o.orderId === page.slice(6)) : null
  const checkoutOrder = orders.find(o => o.orderId === orderId)
  const paymentMeta = paymentStatusMeta(payment?.status)
  const admin = role(auth, 'ADMIN'); const merchant = admin || role(auth, 'MERCHANT')
  const card = (p: CatalogProduct, index: number) => {
    const stock = stocks[p.id]
    return <article className="product-tile" key={p.id}>
      <a href={`#/product/${p.slug}`} className={`product-art product-art-${index % 4}`}>
        <span className="art-symbol">{['◒', '✧', '◈', '⌁'][index % 4]}</span>
        <span className="art-edition">RELIC / {String(index + 1).padStart(3, '0')}</span>
      </a>
      <div className="product-meta"><span>{p.collection?.name || 'RELIC ARCHIVE'}</span><span>ED. {p.editionSize ?? '—'}</span></div>
      <h3><a href={`#/product/${p.slug}`}>{p.name}</a></h3>
      <p>{p.description}</p>
      <div className="product-purchase"><strong>{money(p.price, p.currency)}</strong>
        <button disabled={busy || (stock ? stock.available <= 0 : true)} onClick={() => addToCart(p)}>
          {!stock ? 'CHƯA MỞ BÁN' : stock.available <= 0 ? 'SOLD OUT' : 'THÊM VÀO GIỎ ↗'}
        </button>
      </div><small>{stock ? `Còn ${stock.available}/${p.editionSize ?? stock.onHand} bản` : 'Chưa có tồn kho'}</small>
    </article>
  }
  const empty = (text: string) => <div className="empty"><span>✧</span><p>{text}</p><a href="#/catalog">KHÁM PHÁ SẢN PHẨM ↗</a></div>
  const heading = (over: string, title: string, desc?: string) => <div className="page-heading"><p className="eyebrow">{over}</p><h1>{title}</h1>{desc && <p>{desc}</p>}</div>
  const priceTotal = cart?.totals?.[0]
  return <div className="app-shell">
    <div className="announcement">THE ARCHIVE IS OPEN — MỖI VẬT PHẨM ĐỀU CÓ CÂU CHUYỆN RIÊNG</div>
    <header className="site-header">
      <a className="brand" href="#/home">RELIC<span>✳</span><small>COLLECTIBLE EDITIONS</small></a>
      <nav aria-label="Điều hướng chính"><a href="#/home">Trang chủ</a><a href="#/catalog">Sản phẩm</a><a href="#/collections">Bộ sưu tập</a><a href="#/drops">Limited Drops</a></nav>
      <div className="header-actions">{auth && role(auth, 'CUSTOMER') && <NoticeLink key={auth.account.id} auth={auth}/>}<a href="#/orders">Đơn hàng</a><a href="#/cart">Giỏ hàng <b>{cart?.totalQuantity ?? 0}</b></a><a href="#/account">{auth ? 'Tài khoản' : 'Đăng nhập'}</a></div>
    </header>
    <main className="main-content">
      {message && <div role="status" className="flash success">{message}<button onClick={() => setMessage('')}>×</button></div>}
      {error && <div role="alert" className="flash failure">{error}<button onClick={() => setError('')}>×</button></div>}
      {page === 'home' && <>
        <section className="hero"><div className="hero-copy"><p className="eyebrow">CURATED. NUMBERED. REMEMBERED.</p><h1>Không chỉ là<br/><em>món quà.</em><br/>Là một dấu ấn.</h1><p>Những vật phẩm lưu niệm và đồ sưu tầm được phát hành với số lượng có hạn — mỗi phiên bản mang một mảnh ký ức riêng.</p><div className="hero-actions"><a className="primary-btn" href="#/catalog">KHÁM PHÁ BỘ SƯU TẬP <span>↗</span></a><a href="#/drops">Xem bản giới hạn →</a></div></div><div className="hero-art"><img src={hero} alt="Bộ sưu tập RELIC"/><div className="hero-stamp">THE COLLECTOR'S<br/>ARCHIVE / 2026</div></div></section>
        <div className="ticker"><span>✦ SỐ LƯỢNG MINH BẠCH</span><span>✦ PHIÊN BẢN CÓ HẠN</span><span>✦ THANH TOÁN AN TOÀN</span><span>✦ VẬT PHẨM ĐÁNG LƯU GIỮ</span></div>
        <section className="section"><div className="section-title"><div><p className="eyebrow">01 / SELECTED OBJECTS</p><h2>Đáng để lưu giữ.</h2></div><a href="#/catalog">XEM TẤT CẢ →</a></div><div className="product-grid">{products.slice(0, 4).map(card)}</div></section>
        <TrendingPanel/>
        <CollectorAssistantPanel key={auth?.account.id ?? 'guest'} auth={auth}/>
        <section className="editorial"><span className="oversized-mark">✳</span><div><p className="eyebrow">THE RELIC PHILOSOPHY</p><h2>Một bộ sưu tập.<br/>Một số lượng hữu hạn.<br/><em>Một câu chuyện.</em></h2><p>RELIC hướng đến trải nghiệm sở hữu có giá trị lâu dài thay vì mua sắm đại trà. Chúng tôi công khai số lượng phát hành và số hàng còn có thể đặt mua.</p><a href="#/drops">TÌM HIỂU LIMITED EDITIONS ↗</a></div></section>
      </>}
      {page === 'catalog' && <section className="section">{heading('THE EDITION SHOP', 'Khám phá vật phẩm.', 'Các bản phát hành giới hạn của RELIC.')}<div className="catalog-toolbar"><input aria-label="Tìm sản phẩm" placeholder="Tìm tên, câu chuyện sản phẩm..." value={search} onChange={e => setSearch(e.target.value)}/><span>{visible.length} VẬT PHẨM</span></div><div className="product-grid">{visible.map(card)}</div>{!visible.length && empty('Không tìm thấy vật phẩm phù hợp.')}</section>}
      {page === 'collections' && <section className="section">{heading('THE RELIC ARCHIVES', 'Những bộ sưu tập.', 'Mỗi chủ đề là một kho lưu trữ ký ức.')}{collections.map((c, i) => <a className={`collection-banner collection-${i % 3}`} href={`#/collection/${c.slug}`} key={c.slug}><span>COLLECTION / 0{i + 1}</span><h2>{c.name}</h2><p>{c.description}</p><strong>KHÁM PHÁ ↗</strong></a>)}</section>}
      {page.startsWith('collection/') && <section className="section">{heading('CURATED COLLECTION', collections.find(c => c.slug === page.slice(11))?.name || 'Bộ sưu tập')}<div className="product-grid">{products.filter(p => p.collection?.slug === page.slice(11)).map(card)}</div></section>}
      {page === 'drops' && <section className="section">{heading('LIMITED / NUMBERED', 'Số lượng là hữu hạn.', 'Thông tin minh bạch về quy mô phát hành, đợt mở bán (Drop) và số hàng còn lại.')}<div className="drop-grid">{drops.length > 0 ? drops.map((d, i) => <div className="drop-row" key={d.id}><span className="drop-num">0{i + 1}</span><div><h3>{d.name}</h3><span>EDITION OF {d.editionSize} • GIỚI HẠN {d.perAccountLimit} BẢN/TÀI KHOẢN</span><p style={{ margin: '0.25rem 0', fontSize: '0.85rem', color: '#888' }}>{d.description}</p><small style={{ color: d.status === 'LIVE' ? '#4caf50' : '#ff9800', fontWeight: 'bold' }}>{d.status === 'LIVE' ? '🟢 ĐANG MỞ BÁN' : d.status === 'SCHEDULED' ? `⏳ MỞ BÁN LÚC: ${new Date(d.opensAt).toLocaleString('vi-VN')}` : 'ĐÃ KẾT THÚC'}</small></div><strong style={{ alignSelf: 'center', padding: '0.25rem 0.5rem', background: 'rgba(255,255,255,0.05)', borderRadius: '4px' }}>{d.status}</strong></div>) : products.filter(p => p.limitedEdition).map((p, i) => <div className="drop-row" key={p.id}><span className="drop-num">0{i + 1}</span><div><h3><a href={`#/product/${p.slug}`}>{p.name}</a></h3><span>EDITION OF {p.editionSize}</span></div><strong>{stocks[p.id] ? `${stocks[p.id].available} BẢN CÒN` : 'CHƯA CÓ HÀNG'}</strong><a href={`#/product/${p.slug}`}>↗</a></div>)}</div></section>}
      {detailSlug && !activeProduct && <section className="section">{detail?.product === null ? empty('Không tìm thấy sản phẩm hoặc không tải được chi tiết.') : <p role="status">Đang tải sản phẩm…</p>}</section>}
      {activeProduct && <section className="section">{heading('ARCHIVE / PRODUCT DETAIL', activeProduct.name)}<div className="detail-layout"><div className="detail-art"><span>◈</span><small>RELIC / LIMITED ARTIFACT</small></div><div className="detail-copy"><p className="eyebrow">{activeProduct.collection?.name || 'COLLECTIBLE'} — LIMITED EDITION</p><h2>{activeProduct.name}</h2><p>{activeProduct.description}</p><div className="detail-stats"><div><span>TỔNG PHÁT HÀNH</span><b>{activeProduct.editionSize ?? '—'} bản</b></div><div><span>KHẢ DỤNG</span><b>{activeStock?.available ?? 'Chưa mở'} bản</b></div></div><div className="detail-price"><strong>{money(activeProduct.price, activeProduct.currency)}</strong><button className="primary-btn" disabled={!activeStock?.available || busy} onClick={() => addToCart(activeProduct)}>THÊM VÀO GIỎ ↗</button></div><p className="subnote">Đặt hàng sẽ giữ tồn kho tối đa 15 phút nếu bạn chưa bắt đầu thanh toán. Giao dịch VNPay đang chờ được xử lý theo kết quả xác minh IPN.</p></div></div></section>}
      {page === 'cart' && <section className="section narrow">{heading('YOUR SELECTION', 'Giỏ hàng.', 'Kiểm tra vật phẩm trước khi đặt mua.')}{!auth ? empty('Đăng nhập để xem giỏ hàng.') : !cart?.items.length ? empty('Giỏ hàng của bạn hiện đang trống.') : <div className="panel">{cart.items.map(item => <div className="line-item" key={item.productId}><div><h3>{item.name}</h3><small>{money(item.lineTotal, item.currency)}</small></div><div className="quantity"><button disabled={busy} onClick={() => changeQuantity(item.productId, item.quantity - 1)}>−</button><span>{item.quantity}</span><button disabled={busy} onClick={() => changeQuantity(item.productId, item.quantity + 1)}>+</button></div><button className="text-btn" onClick={() => changeQuantity(item.productId, 0)}>XÓA</button></div>)}<div className="cart-total"><span>TẠM TÍNH</span><strong>{priceTotal ? money(priceTotal.amount, priceTotal.currency) : '—'}</strong></div><div style={{ display: 'flex', gap: '0.75rem', marginTop: '1rem' }}><button className="secondary-btn" disabled={busy} onClick={clearCart}>LÀM TRỐNG GIỎ</button><button className="primary-btn full" disabled={busy} onClick={checkout}>TIẾP TỤC ĐẶT HÀNG →</button></div></div>}</section>}
      {page === 'checkout' && <section className="section narrow checkout-page">
        {heading('03 / PAYMENT', 'Hoàn tất thanh toán.', 'Đơn hàng đã được tạo và đang giữ chỗ trong 15 phút. Kiểm tra thông tin trước khi chuyển sang VNPay.')}
        {!orderId ? empty('Chưa có đơn hàng cần thanh toán.') : <>
          <div className="payment-steps" aria-label="Tiến trình đặt hàng">
            <div className="payment-step complete"><span>01</span><div><strong>GIỎ HÀNG</strong><small>Đã xác nhận</small></div></div>
            <div className="payment-step complete"><span>02</span><div><strong>ĐƠN HÀNG</strong><small>Tạo thành công</small></div></div>
            <div className="payment-step active" aria-current="step"><span>03</span><div><strong>THANH TOÁN</strong><small>Chờ thanh toán</small></div></div>
          </div>
          <div className="payment-layout">
            <div className="panel payment-panel">
              <div className="payment-panel-head"><div><p className="eyebrow">THANH TOÁN AN TOÀN</p><h2>Thanh toán qua VNPay</h2></div><span className="payment-status-badge pending">CHỜ THANH TOÁN</span></div>
              <div className="payment-order-ref"><div><span>MÃ ĐƠN HÀNG</span><code>{orderId}</code></div><button className="secondary-btn" onClick={() => void copyOrderId()}>{copiedOrder ? 'ĐÃ SAO CHÉP' : 'SAO CHÉP'}</button></div>
              <div className="payment-total"><span>TỔNG THANH TOÁN</span><strong>{checkoutOrder ? money(checkoutOrder.subtotal, checkoutOrder.currency) : 'Đang tải…'}</strong></div>
              <p className="payment-description">Bạn sẽ được chuyển đến cổng VNPay Sandbox để nhập thông tin thanh toán. Chỉ xác nhận IPN hợp lệ từ VNPay mới cập nhật trạng thái đơn hàng và tồn kho.</p>
              <button className="primary-btn full payment-submit" disabled={busy} onClick={() => beginPayment()}><span>TIẾP TỤC ĐẾN VNPAY</span><span>↗</span></button>
              <div className="payment-trust"><span>✓</span><p>Giao dịch thử nghiệm · Tiền tệ VND · Thời hạn thanh toán 15 phút</p></div>
            </div>
            <aside className="payment-aside"><p className="eyebrow">TRƯỚC KHI THANH TOÁN</p><h3>Một bước cuối.</h3><ul><li>Kiểm tra tổng tiền và mã đơn hàng.</li><li>Không đóng cửa sổ khi VNPay đang xử lý.</li><li>Quay lại RELIC để xem trạng thái xác nhận.</li></ul><a href="#/orders">XEM ĐƠN HÀNG CỦA TÔI →</a></aside>
          </div>
        </>}
      </section>}
      {page === 'payment' && <section className="section narrow payment-page">
        {heading('PAYMENT / STATUS', 'Trạng thái thanh toán.', 'Kết quả chính thức được xác định bởi IPN đã ký từ VNPay, không chỉ bởi chuyển hướng trình duyệt.')}
        {!auth ? empty('Vui lòng đăng nhập để xem trạng thái.') : <div className={`payment-status-card ${paymentMeta.tone}`}>
          <div className="payment-status-icon" aria-hidden="true">{paymentMeta.icon}</div>
          <div className="payment-status-copy"><p className="eyebrow">ĐƠN HÀNG CỦA BẠN</p><h2>{paymentMeta.label}</h2><p>{paymentMeta.description}</p></div>
          <div className="payment-status-details"><div><span>MÃ ĐƠN HÀNG</span><code>{orderId || 'Không tìm thấy'}</code></div><div><span>MÃ THAM CHIẾU</span><code>{payment?.txnRef || 'Đang chờ tạo'}</code></div><div><span>SỐ TIỀN</span><strong>{payment ? money(payment.amountVnd, 'VND') : '—'}</strong></div><div><span>PHẢN HỒI VNPay</span><strong>{payment?.responseCode || 'Đang chờ IPN'}</strong></div></div>
          {paymentReturn && <div className={`payment-return-note ${paymentReturn === 'verified' ? 'verified' : 'unverified'}`}>{paymentReturn === 'verified' ? 'Đã nhận chuyển hướng có chữ ký từ VNPay. Đang đối chiếu IPN…' : 'Chuyển hướng từ VNPay chưa xác thực. Trạng thái đơn hàng vẫn chỉ dựa trên IPN.'}</div>}
          <div className="payment-status-actions"><button className="primary-btn" onClick={refreshPayment} disabled={busy}>KIỂM TRA TRẠNG THÁI ↻</button><a className="secondary-btn" href="#/orders">XEM ĐƠN HÀNG</a></div>
        </div>}
      </section>}
      {page === 'orders' && <section className="section narrow">{heading('MEMBER / ORDERS', 'Đơn hàng của tôi.')}{!auth ? empty('Đăng nhập để xem đơn hàng.') : !orders.length ? empty('Bạn chưa có đơn hàng.') : <div className="panel">{orders.map(o => <div className="line-item" key={o.orderId}><div><h3><a href={`#/order/${o.orderId}`}>#{o.orderId.slice(0, 8).toUpperCase()}</a></h3><small>{o.status}</small></div><strong>{money(o.subtotal, o.currency)}</strong><a href={`#/order/${o.orderId}`}>CHI TIẾT ↗</a></div>)}</div>}</section>}
      {orderDetail && <section className="section narrow">{heading('ORDER / DETAIL', 'Chi tiết đơn hàng.') }<div className="panel"><div className="mono-id">{orderDetail.orderId}</div><h3>Trạng thái: {orderDetail.status}</h3>{orderDetail.items?.map((i, n) => <div className="line-item" key={n}><span>{i.name} × {i.quantity}</span><strong>{money(i.lineTotal, orderDetail.currency)}</strong></div>)}<div className="cart-total"><span>TỔNG CỘNG</span><strong>{money(orderDetail.subtotal, orderDetail.currency)}</strong></div>{orderDetail.status === 'PENDING_CONFIRMATION' && <><div className="order-actions"><button className="secondary-btn order-action cancel-order" disabled={busy} onClick={() => cancelOrder(orderDetail.orderId)}>HỦY ĐƠN HÀNG</button><button className="primary-btn order-action" disabled={busy} onClick={() => continueCheckout(orderDetail.orderId)}>TIẾP TỤC THANH TOÁN ↗</button></div><p className="subnote order-action-note">Đơn hàng đang được giữ trong thời gian giới hạn. Bạn có thể hủy để trả lại số lượng hoặc tiếp tục sang VNPay.</p></>}</div></section>}
      {(page === 'login' || page === 'register') && <section className="section narrow">{heading('MEMBER / ACCESS', page === 'login' ? 'Đăng nhập RELIC.' : 'Tạo tài khoản.') }<div className="panel"><form className="auth-form" onSubmit={e => passwordAuth(page === 'register' ? 'register' : 'login', e)}><label>Email<input type="email" required value={email} onChange={e => setEmail(e.target.value)} placeholder="ban@example.com"/></label><label>Mật khẩu<input type="password" required minLength={8} value={password} onChange={e => setPassword(e.target.value)}/></label><button className="primary-btn full" disabled={busy}>{page === 'login' ? 'ĐĂNG NHẬP →' : 'ĐĂNG KÝ →'}</button></form><div className="auth-divider">HOẶC</div><GoogleLoginButton clientId={googleClientId} onCredential={signInGoogle} isLinking={!!auth}/><p className="subnote">{page === 'login' ? <a href="#/register">Chưa có tài khoản? Đăng ký →</a> : <a href="#/login">Đã có tài khoản? Đăng nhập →</a>}</p></div></section>}
      {page === 'account' && <section className="section narrow">{heading('MY RELIC / PROFILE', 'Tài khoản của tôi.')}{auth ? <div className="panel"><p className="eyebrow">THÀNH VIÊN RELIC</p><h2>{auth.account.email}</h2><p>Vai trò: {auth.account.roles.join(' / ')}</p><p>Trạng thái: {auth.account.status}</p><div className="auth-divider">LIÊN KẾT GOOGLE</div><GoogleLoginButton clientId={googleClientId} onCredential={signInGoogle} isLinking={!!auth}/><div className="account-actions"><a href="#/orders">ĐƠN HÀNG →</a>{role(auth, 'CUSTOMER') && <><a href="#/notices">THÔNG BÁO →</a><a href="#/certificates">CHỨNG NHẬN →</a></>}{admin && <a href="#/admin/reports">BÁO CÁO PDF →</a>}{merchant && <><a href="#/admin/orders">KHU QUẢN TRỊ →</a><a href="#/admin/drops">QUẢN LÝ DROP →</a><a href="#/admin/catalog-dashboard">CATALOG DASHBOARD →</a><a href="#/admin/analytics">ANALYTICS →</a></>}<button className="text-btn" onClick={() => { clearSession(); setAuth(null); navigate('home') }}>ĐĂNG XUẤT</button></div></div> : <div className="panel"><p>Đăng nhập để quản lý bộ sưu tập và đơn hàng.</p><a href="#/login" className="primary-btn">ĐĂNG NHẬP →</a></div>}</section>}
      {page === 'notices' && <section className="section narrow">{heading('MY RELIC / NOTICE', 'Thông báo của tôi.')}{auth && role(auth, 'CUSTOMER') ? <NoticePanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu đăng nhập tài khoản khách hàng.')}</section>}
      {page === 'certificates' && <section className="section narrow">{heading('MY RELIC / CERTIFICATES', 'Chứng nhận sưu tầm.')}{auth && role(auth, 'CUSTOMER') ? <CertificatePanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu đăng nhập tài khoản khách hàng.')}</section>}
      {page === 'admin/analytics' && <section className="section">{heading('BACK OFFICE / KAFKA', 'Analytics & Trending.')}{merchant && auth ? <AdminAnalyticsPanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/catalog-dashboard' && <section className="section">{heading('BACK OFFICE / GRAPHQL', 'Tổng quan Catalog.')}{merchant && auth ? <AdminCatalogGraphqlPanel key={auth.account.id} auth={auth}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/reports' && <section className="section">{heading('BACK OFFICE / REPORTS', 'Báo cáo PDF.')}{admin && auth ? <AdminReportsPanel auth={auth} drops={drops}/> : empty('Chỉ Admin được xuất báo cáo.')}</section>}
      {page === 'admin/drops' && <section className="section">{heading('BACK OFFICE / DROPS', 'Quản lý đợt mở bán.')}{merchant && auth ? <AdminDropPanel auth={auth} products={adminProducts} drops={drops} onCreated={reloadCatalog}/> : empty('Yêu cầu quyền Merchant hoặc Admin.')}</section>}
      {page === 'admin/orders'  && <section className="section">{heading('BACK OFFICE / ORDERS', 'Quản lý đơn hàng.')}{!merchant ? empty('Yêu cầu quyền Merchant hoặc Admin.') : <AdminOrders auth={auth!} busy={busy} run={run}/>}</section>}
      {page === 'admin/users' && <section className="section">{heading('BACK OFFICE / USERS', 'Người dùng.')}{!admin ? empty('Chỉ Admin được xem danh sách người dùng.') : <div className="panel data-table">{users.map(u => <div className="line-item" key={u.id}><strong>{u.email}</strong><span>{u.roles.join(', ')}</span><small>{u.status}</small>{!u.roles.includes('MERCHANT') && u.status === 'ACTIVE' && <button className="secondary-btn" disabled={busy} onClick={() => grantMerchant(u.id)}>CẤP MERCHANT</button>}</div>)}</div>}</section>}
      {page === 'admin/inventory' && <section className="section">{heading('BACK OFFICE / INVENTORY', 'Kho hàng giới hạn.')}{!merchant ? empty('Yêu cầu quyền Merchant hoặc Admin.') : <div className="panel data-table">{adminProducts.map(p => <div className="line-item" key={p.id}><div><strong>{p.name}</strong><small>Giới hạn: {p.editionSize ?? '—'} • {p.status}</small></div><span>{stocks[p.id] ? `Còn ${stocks[p.id].available}` : 'Chưa khởi tạo'}</span>{!stocks[p.id] && p.status === 'ACTIVE' && <button className="secondary-btn" disabled={busy} onClick={() => initStock(p.id, p.editionSize)}>TẠO TỒN KHO</button>}</div>)}</div>}</section>}
      {page === 'admin/products' && <section className="section">{heading('BACK OFFICE / CATALOG', 'Quản lý sản phẩm.')}{!merchant ? empty('Yêu cầu quyền Merchant hoặc Admin.') : <div className="admin-grid"><form className="panel auth-form" onSubmit={createProduct}><h2>Thêm bản giới hạn</h2><label>Tên sản phẩm<input required value={formName} onChange={e => setFormName(e.target.value)}/></label><label>Slug<input required value={formSlug} onChange={e => setFormSlug(e.target.value)}/></label><label>Mô tả<textarea required value={formDescription} onChange={e => setFormDescription(e.target.value)}/></label><label>Giá VND<input type="number" min="0" required value={formPrice} onChange={e => setFormPrice(e.target.value)}/></label><label>Số lượng phát hành<input type="number" min="1" required value={formEdition} onChange={e => setFormEdition(e.target.value)}/></label><label>Bộ sưu tập<select value={formCollection} onChange={e => setFormCollection(e.target.value)}>{collections.map(c => <option value={c.slug} key={c.slug}>{c.name}</option>)}</select></label><button className="primary-btn full" disabled={busy}>TẠO SẢN PHẨM</button></form><div className="panel"><h2>Sản phẩm đã có <button className="text-btn" onClick={refreshAdmin}>↻</button></h2>{adminProducts.map(p => <div className="line-item" key={p.id}><div><b>{p.name}</b><small>{p.status} • {p.editionSize} bản</small></div>{p.status === 'ACTIVE' && <button className="text-btn" disabled={busy} onClick={() => archiveProduct(p.id)}>LƯU TRỮ</button>}</div>)}</div></div>}</section>}
      {!['home', 'catalog', 'collections', 'drops', 'cart', 'checkout', 'payment', 'orders', 'login', 'register', 'account', 'notices', 'certificates', 'admin/catalog-dashboard', 'admin/analytics', 'admin/reports', 'admin/drops', 'admin/orders', 'admin/users', 'admin/inventory', 'admin/products'].includes(page) && !page.startsWith('product/') && !page.startsWith('collection/') && !page.startsWith('order/') && <section className="section">{heading('404 / ARCHIVE', 'Không tìm thấy trang.')}{empty('Đường dẫn này không tồn tại trong RELIC.')}</section>}
    </main>
    <footer className="site-footer"><a className="footer-brand" href="#/home">RELIC ✳</a><p>LIMITED COLLECTIBLES. INFINITE MEMORIES.</p><div><a href="#/catalog">Shop</a><a href="#/drops">Limited Drops</a><a href="#/account">Account</a>{merchant && <a href="#/admin/catalog-dashboard">Catalog Dashboard</a>}{merchant && <a href="#/admin/analytics">Analytics</a>}{merchant && <a href="#/admin/products">Admin Products</a>}{merchant && <a href="#/admin/drops">Drops Admin</a>}{merchant && <a href="#/admin/inventory">Inventory</a>}{merchant && <a href="#/admin/orders">Orders</a>}{admin && <a href="#/admin/users">Users</a>}{admin && <a href="#/admin/reports">Reports</a>}</div><small>API STATUS: {health} · DEMO SANDBOX · © RELIC 2026</small></footer>
  </div>
}

function AdminOrders({ auth, busy, run }: { auth: AuthResult; busy: boolean; run: (fn: () => Promise<void>) => Promise<void> }) {
  const [all, setAll] = useState<DetailedOrder[]>([])
  const refresh = useCallback(async () => { setAll(await protectedApi<DetailedOrder[]>(base, 'orders/admin', auth)) }, [auth])
  useEffect(() => { void refresh().catch(() => {}) }, [refresh])
  const action = (id: string, type: 'confirm' | 'cancel') => void run(async () => {
    await protectedApi(base, `orders/${id}/${type}`, auth, 'POST'); await refresh()
  })
  return <div className="panel data-table">{!all.length ? <p>Chưa có đơn hàng nào.</p> : all.map(o => <div className="line-item" key={o.orderId}><div><h3>#{o.orderId.slice(0, 8)}</h3><small>{o.status} — {money(o.subtotal, o.currency)}</small></div>{o.status === 'PENDING_CONFIRMATION' && <div className="admin-actions"><button disabled={busy} className="secondary-btn" onClick={() => action(o.orderId, 'confirm')}>XÁC NHẬN ĐƠN CHƯA TRẢ ONLINE</button><button disabled={busy} className="text-btn" onClick={() => action(o.orderId, 'cancel')}>HỦY</button></div>}</div>)}</div>
}

export default App
