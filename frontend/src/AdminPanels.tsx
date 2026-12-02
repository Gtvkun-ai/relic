import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { createPortal } from 'react-dom'
import type { CatalogCollection } from './api-catalog'
import { protectedApi } from './api-payment'
import { authenticatedFetch, type AccountView, type AuthResult } from './auth'

export type AdminProduct = {
  id: string
  slug: string
  name: string
  description: string
  price: number
  currency: string
  status: string
  collectionSlug: string | null
  limitedEdition: boolean
  editionSize: number
}

export type Stock = {
  productId: string
  onHand: number
  reserved: number
  available: number
  version?: number
}

type UserPageResponse = {
  items: AccountView[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

type AdminOrderItem = {
  productId: string
  slug: string
  name: string
  unitPrice: number
  currency: string
  quantity: number
  lineTotal: number
}

type AdminOrder = {
  orderId: string
  sourceCartId: string
  buyerId: string
  buyerEmail: string | null
  status: 'PENDING_CONFIRMATION' | 'CONFIRMED' | 'CANCELLED' | string
  currency: string
  subtotal: number
  version: number
  onlinePaymentStarted: boolean
  reservationExpiresAt: string
  items: AdminOrderItem[]
  createdAt: string
  updatedAt: string
  confirmedAt: string | null
  cancelledAt: string | null
}

type AdminOrderPage = {
  items: AdminOrder[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

type AdminPaymentDetail = {
  orderId: string
  txnRef: string
  status: 'PENDING' | 'SUCCEEDED' | 'FAILED' | string
  amountVnd: number
  providerTransactionNo: string | null
  responseCode: string | null
  createdAt: string
  nextCheckAt: string | null
  settledAt: string | null
}

const money = (n: number, currency = 'VND') =>
  new Intl.NumberFormat('vi-VN', { style: 'currency', currency, maximumFractionDigits: 0 }).format(n)

const fmtTime = (iso?: string | null) => (iso ? new Date(iso).toLocaleString('vi-VN') : '—')

const orderStatusLabel = (status: string) => {
  switch (status) {
    case 'PENDING_CONFIRMATION': return 'Chờ xác nhận'
    case 'CONFIRMED': return 'Đã xác nhận'
    case 'CANCELLED': return 'Đã hủy'
    default: return status
  }
}

const orderStatusTone = (status: string) => {
  switch (status) {
    case 'CONFIRMED': return 'is-success'
    case 'PENDING_CONFIRMATION': return 'is-warning'
    case 'CANCELLED': return 'is-muted'
    default: return 'is-muted'
  }
}

/* ================================================================
   NHÓM 1 — QUẢN LÝ SẢN PHẨM (Tạo / Sửa / Lưu trữ / Kích hoạt lại)
   ================================================================ */
export function AdminProductsPanel({
  base,
  auth,
  products,
  collections,
  busy,
  run,
  onSuccess,
  onRefresh,
}: {
  base: string
  auth: AuthResult
  products: AdminProduct[]
  collections: CatalogCollection[]
  busy: boolean
  run: (fn: () => Promise<void>) => Promise<void>
  onSuccess: (msg: string) => void
  onRefresh: () => Promise<void>
}) {
  const [editing, setEditing] = useState<AdminProduct | null>(null)
  const [formName, setFormName] = useState('')
  const [formSlug, setFormSlug] = useState('')
  const [formDescription, setFormDescription] = useState('')
  const [formPrice, setFormPrice] = useState('690000')
  const [formEdition, setFormEdition] = useState('50')
  const [formCollection, setFormCollection] = useState('print-editions')
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'ACTIVE' | 'ARCHIVED'>('ALL')
  const [query, setQuery] = useState('')

  useEffect(() => {
    if (collections.length && !collections.some(c => c.slug === formCollection)) {
      setFormCollection(collections[0].slug)
    }
  }, [collections, formCollection])

  const startEdit = (product: AdminProduct) => {
    setEditing(product)
    setFormName(product.name)
    setFormSlug(product.slug)
    setFormDescription(product.description ?? '')
    setFormPrice(String(product.price ?? 0))
    setFormEdition(String(product.editionSize ?? 1))
    setFormCollection(product.collectionSlug || collections[0]?.slug || 'print-editions')
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  const resetForm = () => {
    setEditing(null)
    setFormName('')
    setFormSlug('')
    setFormDescription('')
    setFormPrice('690000')
    setFormEdition('50')
  }

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    void run(async () => {
      if (editing) {
        await protectedApi(base, `admin/products/${editing.id}`, auth, 'PUT', {
          name: formName.trim(),
          description: formDescription.trim(),
          price: Number(formPrice),
        })
        await onRefresh()
        resetForm()
        onSuccess(`Đã cập nhật sản phẩm "${formName.trim()}".`)
      } else {
        await protectedApi(base, 'admin/products', auth, 'POST', {
          slug: formSlug.trim(),
          name: formName.trim(),
          description: formDescription.trim(),
          price: Number(formPrice),
          collectionSlug: formCollection,
          editionSize: Number(formEdition),
        })
        await onRefresh()
        resetForm()
        onSuccess('Đã tạo sản phẩm mới. Hãy vào mục Kho để khởi tạo tồn kho trước khi mở bán.')
      }
    })
  }

  const archiveProduct = (p: AdminProduct) =>
    void run(async () => {
      await protectedApi(base, `admin/products/${p.id}`, auth, 'DELETE')
      await onRefresh()
      if (editing?.id === p.id) resetForm()
      onSuccess(`Đã lưu trữ sản phẩm "${p.name}".`)
    })

  const activateProduct = (p: AdminProduct) =>
    void run(async () => {
      await protectedApi(base, `admin/products/${p.id}/activate`, auth, 'POST')
      await onRefresh()
      onSuccess(`Đã kích hoạt lại sản phẩm "${p.name}".`)
    })

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    return products.filter(p => {
      if (statusFilter !== 'ALL' && p.status !== statusFilter) return false
      if (q && !p.name.toLowerCase().includes(q) && !p.slug.toLowerCase().includes(q)) return false
      return true
    })
  }, [products, statusFilter, query])

  return (
    <div className="admin-grid">
      <form className="panel auth-form" onSubmit={handleSubmit}>
        <div className="admin-card-head">
          <div>
            <p className="eyebrow">{editing ? 'CHỈNH SỬA SẢN PHẨM' : 'PHÁT HÀNH MỚI'}</p>
            <h2>{editing ? `Sửa: ${editing.name}` : 'Thêm bản giới hạn'}</h2>
          </div>
          {editing && (
            <button type="button" className="text-btn" disabled={busy} onClick={resetForm}>
              Hủy sửa
            </button>
          )}
        </div>

        <label>
          Tên sản phẩm
          <input required maxLength={220} value={formName} onChange={e => setFormName(e.target.value)} />
        </label>

        <label>
          Slug {editing && <span className="subnote">(không đổi sau phát hành)</span>}
          <input
            required
            maxLength={140}
            value={formSlug}
            disabled={!!editing}
            onChange={e => setFormSlug(e.target.value)}
          />
        </label>

        <label>
          Mô tả
          <textarea
            required
            rows={4}
            maxLength={1600}
            value={formDescription}
            onChange={e => setFormDescription(e.target.value)}
          />
        </label>

        <div className="admin-form-row">
          <label>
            Giá VND
            <input
              type="number"
              min="0"
              step="1000"
              required
              value={formPrice}
              onChange={e => setFormPrice(e.target.value)}
            />
          </label>
          <label>
            Số lượng phát hành {editing && <span className="subnote">(cố định)</span>}
            <input
              type="number"
              min="1"
              required
              disabled={!!editing}
              value={formEdition}
              onChange={e => setFormEdition(e.target.value)}
            />
          </label>
        </div>

        {!editing && (
          <label>
            Bộ sưu tập
            <select value={formCollection} onChange={e => setFormCollection(e.target.value)}>
              {collections.map(c => (
                <option value={c.slug} key={c.slug}>{c.name}</option>
              ))}
            </select>
          </label>
        )}

        <div className="admin-inline-actions">
          <button className="primary-btn full" disabled={busy}>
            {busy ? 'ĐANG LƯU…' : editing ? 'LƯU THAY ĐỔI →' : 'TẠO SẢN PHẨM →'}
          </button>
        </div>
      </form>

      <div className="panel">
        <div className="admin-card-head">
          <div>
            <p className="eyebrow">DANH MỤC ({filtered.length} / {products.length})</p>
            <h2>Sản phẩm đã có</h2>
          </div>
          <button
            type="button"
            className="secondary-btn"
            disabled={busy}
            onClick={() => void run(async () => { await onRefresh(); onSuccess('Đã làm mới danh sách sản phẩm.') })}
          >
            Làm mới ↻
          </button>
        </div>

        <div className="admin-filter-bar">
          <input
            aria-label="Tìm sản phẩm theo tên hoặc slug"
            placeholder="Tìm theo tên hoặc slug…"
            value={query}
            onChange={e => setQuery(e.target.value)}
          />
          <div className="admin-pill-group">
            {(['ALL', 'ACTIVE', 'ARCHIVED'] as const).map(st => (
              <button
                key={st}
                type="button"
                className={`admin-pill${statusFilter === st ? ' is-active' : ''}`}
                onClick={() => setStatusFilter(st)}
              >
                {st === 'ALL' ? 'Tất cả' : st === 'ACTIVE' ? 'Đang bán' : 'Lưu trữ'}
              </button>
            ))}
          </div>
        </div>

        <div className="data-table">
          {filtered.length === 0 ? (
            <p className="subnote">Không có sản phẩm nào khớp bộ lọc.</p>
          ) : (
            filtered.map(p => (
              <div className={`line-item admin-list-row${editing?.id === p.id ? ' is-editing' : ''}`} key={p.id}>
                <div className="admin-list-main">
                  <div className="admin-list-title">
                    <b>{p.name}</b>
                    <span className={`admin-badge ${p.status === 'ACTIVE' ? 'is-success' : 'is-muted'}`}>
                      {p.status}
                    </span>
                  </div>
                  <small>
                    <code>{p.slug}</code> · {money(p.price ?? 0, p.currency || 'VND')} · Giới hạn {p.editionSize ?? '—'} bản
                  </small>
                </div>
                <div className="admin-inline-actions">
                  <button type="button" className="secondary-btn" disabled={busy} onClick={() => startEdit(p)}>
                    Sửa
                  </button>
                  {p.status === 'ACTIVE' ? (
                    <button type="button" className="text-btn" disabled={busy} onClick={() => archiveProduct(p)}>
                      Lưu trữ
                    </button>
                  ) : (
                    <button
                      type="button"
                      className="secondary-btn admin-btn-activate"
                      disabled={busy}
                      onClick={() => activateProduct(p)}
                    >
                      Kích hoạt lại
                    </button>
                  )}
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  )
}

/* ================================================================
   NHÓM 1 — QUẢN LÝ KHO (on_hand / reserved / available + Restock)
   ================================================================ */
export function AdminInventoryPanel({
  base,
  auth,
  products,
  stocks,
  stockFresh,
  busy,
  run,
  onSuccess,
  onRefreshCatalog,
}: {
  base: string
  auth: AuthResult
  products: AdminProduct[]
  stocks: Record<string, Stock>
  stockFresh: boolean
  busy: boolean
  run: (fn: () => Promise<void>) => Promise<void>
  onSuccess: (msg: string) => void
  onRefreshCatalog: () => Promise<void>
}) {
  const [restockInputs, setRestockInputs] = useState<Record<string, string>>({})
  const [initInputs, setInitInputs] = useState<Record<string, string>>({})
  const [query, setQuery] = useState('')

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    return products.filter(p => !q || p.name.toLowerCase().includes(q) || p.slug.toLowerCase().includes(q))
  }, [products, query])

  const stats = useMemo(() => {
    let initialized = 0
    let low = 0
    let out = 0
    for (const p of products) {
      if (p.status !== 'ACTIVE') continue
      const s = stocks[p.id]
      if (!s) continue
      initialized++
      if (s.available <= 0) out++
      else if (s.available <= 5) low++
    }
    return { active: products.filter(p => p.status === 'ACTIVE').length, initialized, low, out }
  }, [products, stocks])

  const handleInit = (p: AdminProduct) => {
    const raw = initInputs[p.id] ?? String(p.editionSize ?? 1)
    const onHand = Number(raw)
    if (!Number.isInteger(onHand) || onHand < 0) return
    void run(async () => {
      await protectedApi(base, `admin/inventory/${p.id}/initialize`, auth, 'POST', { onHand })
      await onRefreshCatalog()
      window.dispatchEvent(new Event('relic-stock-refresh'))
      onSuccess(`Đã khởi tạo tồn kho ${onHand} bản cho "${p.name}".`)
    })
  }

  const handleRestock = (p: AdminProduct) => {
    const raw = restockInputs[p.id] ?? '1'
    const quantity = Number(raw)
    if (!Number.isInteger(quantity) || quantity < 1) return
    void run(async () => {
      const updated = await protectedApi<Stock>(base, `admin/inventory/${p.id}/restock`, auth, 'POST', { quantity })
      setRestockInputs(prev => ({ ...prev, [p.id]: '1' }))
      window.dispatchEvent(new Event('relic-stock-refresh'))
      onSuccess(
        `Đã nhập thêm +${quantity} bản cho "${p.name}" (Tồn thực: ${updated.onHand}, Khả dụng: ${updated.available}).`
      )
    })
  }

  return (
    <div className="admin-stack">
      <div className="admin-mini-stats">
        <div className="panel admin-mini-stat"><span>SẢN PHẨM ACTIVE</span><strong>{stats.active}</strong></div>
        <div className="panel admin-mini-stat"><span>ĐÃ MỞ KHO</span><strong>{stats.initialized}</strong></div>
        <div className="panel admin-mini-stat"><span>SẮP HẾT (≤5)</span><strong className="is-warn">{stats.low}</strong></div>
        <div className="panel admin-mini-stat"><span>HẾT HÀNG</span><strong className="is-danger">{stats.out}</strong></div>
      </div>

      <div className="panel">
        <div className="admin-filter-bar">
          <input
            aria-label="Tìm sản phẩm trong kho"
            placeholder="Tìm sản phẩm theo tên hoặc slug…"
            value={query}
            onChange={e => setQuery(e.target.value)}
          />
          <button
            type="button"
            className="secondary-btn"
            disabled={busy}
            onClick={() => window.dispatchEvent(new Event('relic-stock-refresh'))}
          >
            Đồng bộ kho ↻
          </button>
        </div>

        <div className="data-table">
          {filtered.map(p => {
            const stock = stocks[p.id]
            const edition = p.editionSize ?? null
            const maxAdd = stock && edition !== null ? Math.max(0, edition - stock.onHand) : null
            const pct = stock && stock.onHand > 0 ? Math.round((stock.available / stock.onHand) * 100) : 0
            const badge = !stockFresh
              ? { label: 'ĐANG ĐỒNG BỘ', cls: 'is-muted' }
              : !stock
              ? { label: 'CHƯA KHỞI TẠO', cls: 'is-muted' }
              : stock.available <= 0
              ? { label: 'HẾT HÀNG', cls: 'is-danger' }
              : stock.available <= 5
              ? { label: 'SẮP HẾT', cls: 'is-warning' }
              : { label: 'SẴN SÀNG', cls: 'is-success' }

            return (
              <div className="line-item admin-inv-row" key={p.id}>
                <div className="admin-inv-info">
                  <div className="admin-list-title">
                    <b>{p.name}</b>
                    <span className={`admin-badge ${badge.cls}`}>{badge.label}</span>
                    {p.status !== 'ACTIVE' && <span className="admin-badge is-muted">{p.status}</span>}
                  </div>
                  <small>
                    <code>{p.slug}</code> · Giới hạn ấn bản: {edition ?? 'Không giới hạn'}
                  </small>
                  {stock && (
                    <div className="admin-inv-metrics">
                      <span className="admin-metric-chip">Tồn thực (on_hand): <b>{stock.onHand}</b></span>
                      <span className="admin-metric-chip">Đang giữ (reserved): <b>{stock.reserved}</b></span>
                      <span className="admin-metric-chip is-highlight">Khả dụng (available): <b>{stock.available}</b></span>
                      {stock.version !== undefined && <span className="subnote">v{stock.version}</span>}
                    </div>
                  )}
                  {stock && (
                    <div className="admin-inv-bar">
                      <div className="admin-inv-bar-fill" style={{ width: `${pct}%` }} />
                    </div>
                  )}
                </div>

                <div className="admin-inv-controls">
                  {stockFresh && !stock && p.status === 'ACTIVE' && (
                    <div className="admin-qty-group">
                      <input
                        type="number"
                        min={0}
                        max={edition ?? undefined}
                        aria-label={`Tồn kho khởi tạo cho ${p.name}`}
                        value={initInputs[p.id] ?? String(edition ?? 1)}
                        onChange={e => setInitInputs(prev => ({ ...prev, [p.id]: e.target.value }))}
                      />
                      <button
                        type="button"
                        className="secondary-btn"
                        disabled={busy || !stockFresh}
                        onClick={() => handleInit(p)}
                      >
                        Khởi tạo kho
                      </button>
                    </div>
                  )}

                  {stockFresh && stock && p.status === 'ACTIVE' && (
                    <div className="admin-restock-box">
                      <div className="admin-qty-group">
                        <input
                          type="number"
                          min={1}
                          max={maxAdd !== null && maxAdd > 0 ? maxAdd : undefined}
                          aria-label={`Số lượng nhập thêm cho ${p.name}`}
                          value={restockInputs[p.id] ?? '1'}
                          onChange={e => setRestockInputs(prev => ({ ...prev, [p.id]: e.target.value }))}
                        />
                        <button
                          type="button"
                          className="secondary-btn"
                          disabled={busy || (maxAdd !== null && maxAdd === 0)}
                          onClick={() => handleRestock(p)}
                        >
                          + Nhập thêm
                        </button>
                      </div>
                      {maxAdd !== null && (
                        <small className="subnote">
                          {maxAdd === 0 ? 'Đã đạt tối đa giới hạn ấn bản' : `Có thể nhập tối đa +${maxAdd}`}
                        </small>
                      )}
                    </div>
                  )}
                </div>
              </div>
            )
          })}
        </div>
      </div>
    </div>
  )
}

/* ================================================================
   NHÓM 2 — QUẢN LÝ NGƯỜI DÙNG (Phân trang, lọc, Merchant 2 chiều, Khoá/Mở)
   ================================================================ */
export function AdminUsersPanel({
  base,
  auth,
  busy,
  run,
  onSuccess,
}: {
  base: string
  auth: AuthResult
  busy: boolean
  run: (fn: () => Promise<void>) => Promise<void>
  onSuccess: (msg: string) => void
}) {
  const [emailInput, setEmailInput] = useState('')
  const [emailQuery, setEmailQuery] = useState('')
  const [roleFilter, setRoleFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<UserPageResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')

  useEffect(() => {
    const t = window.setTimeout(() => {
      setEmailQuery(emailInput.trim())
      setPage(0)
    }, 250)
    return () => window.clearTimeout(t)
  }, [emailInput])

  const load = useCallback(async () => {
    setLoading(true)
    setLoadError('')
    try {
      const params = new URLSearchParams({ page: String(page), size: '12' })
      if (emailQuery) params.set('email', emailQuery)
      if (roleFilter) params.set('role', roleFilter)
      if (statusFilter) params.set('status', statusFilter)
      const res = await protectedApi<UserPageResponse>(base, `admin/identity/users?${params.toString()}`, auth)
      setData(res)
    } catch (e) {
      setLoadError(e instanceof Error ? e.message : 'Không tải được danh sách người dùng.')
    } finally {
      setLoading(false)
    }
  }, [base, auth, page, emailQuery, roleFilter, statusFilter])

  useEffect(() => {
    void load()
  }, [load])

  const grantMerchant = (u: AccountView) =>
    void run(async () => {
      await protectedApi(base, `admin/identity/users/${u.id}/merchant`, auth, 'POST')
      await load()
      onSuccess(`Đã cấp quyền MERCHANT cho ${u.email}. Người dùng cần đăng nhập lại để cập nhật JWT.`)
    })

  const revokeMerchant = (u: AccountView) =>
    void run(async () => {
      await protectedApi(base, `admin/identity/users/${u.id}/merchant`, auth, 'DELETE')
      await load()
      onSuccess(`Đã gỡ quyền MERCHANT của ${u.email} (vẫn giữ CUSTOMER).`)
    })

  const toggleStatus = (u: AccountView, nextStatus: 'ACTIVE' | 'SUSPENDED') =>
    void run(async () => {
      await protectedApi(base, `admin/identity/users/${u.id}/status`, auth, 'POST', { status: nextStatus })
      await load()
      onSuccess(
        nextStatus === 'SUSPENDED'
          ? `Đã khoá tài khoản ${u.email}. Tài khoản này sẽ bị chặn đăng nhập.`
          : `Đã mở khoá tài khoản ${u.email}.`
      )
    })

  return (
    <div className="panel">
      <div className="admin-filter-bar">
        <input
          aria-label="Tìm kiếm theo email"
          placeholder="Tìm theo email người dùng…"
          value={emailInput}
          onChange={e => setEmailInput(e.target.value)}
        />
        <select
          aria-label="Lọc theo vai trò"
          value={roleFilter}
          onChange={e => { setRoleFilter(e.target.value); setPage(0) }}
        >
          <option value="">Tất cả vai trò</option>
          <option value="CUSTOMER">CUSTOMER</option>
          <option value="MERCHANT">MERCHANT</option>
          <option value="ADMIN">ADMIN</option>
        </select>
        <select
          aria-label="Lọc theo trạng thái"
          value={statusFilter}
          onChange={e => { setStatusFilter(e.target.value); setPage(0) }}
        >
          <option value="">Tất cả trạng thái</option>
          <option value="ACTIVE">ACTIVE</option>
          <option value="SUSPENDED">SUSPENDED</option>
          <option value="DISABLED">DISABLED</option>
        </select>
        <button type="button" className="secondary-btn" disabled={loading} onClick={() => void load()}>
          {loading ? 'Đang tải…' : 'Làm mới ↻'}
        </button>
      </div>

      {loadError && <p role="alert" className="flash failure">{loadError}</p>}

      {loading && !data ? (
        <p className="subnote">Đang tải danh sách tài khoản…</p>
      ) : !data?.items.length ? (
        <p className="subnote">Không có người dùng nào phù hợp bộ lọc.</p>
      ) : (
        <div className="data-table">
          {data.items.map(u => {
            const isTargetAdmin = u.roles.includes('ADMIN')
            const isMerchant = u.roles.includes('MERCHANT')
            const isSelf = u.id === auth.account.id
            const statusTone = u.status === 'ACTIVE' ? 'is-success' : u.status === 'SUSPENDED' ? 'is-danger' : 'is-muted'
            return (
              <div className="line-item admin-list-row" key={u.id}>
                <div className="admin-list-main">
                  <div className="admin-list-title">
                    <strong>{u.email}</strong>
                    {isSelf && <span className="admin-badge is-info">BẠN</span>}
                    <span className={`admin-badge ${statusTone}`}>{u.status}</span>
                  </div>
                  <div className="admin-role-chips">
                    {u.roles.map(r => (
                      <span
                        key={r}
                        className={`admin-role-chip${r === 'ADMIN' ? ' is-admin' : r === 'MERCHANT' ? ' is-merchant' : ''}`}
                      >
                        {r}
                      </span>
                    ))}
                  </div>
                </div>

                <div className="admin-inline-actions">
                  {isTargetAdmin ? (
                    <span className="subnote">Tài khoản quản trị (được bảo vệ)</span>
                  ) : (
                    <>
                      {!isMerchant && u.status === 'ACTIVE' && (
                        <button type="button" className="secondary-btn" disabled={busy} onClick={() => grantMerchant(u)}>
                          Cấp Merchant
                        </button>
                      )}
                      {isMerchant && (
                        <button type="button" className="text-btn" disabled={busy} onClick={() => revokeMerchant(u)}>
                          Gỡ Merchant
                        </button>
                      )}
                      {u.status === 'ACTIVE' ? (
                        <button
                          type="button"
                          className="secondary-btn admin-btn-danger"
                          disabled={busy}
                          onClick={() => toggleStatus(u, 'SUSPENDED')}
                        >
                          Khoá
                        </button>
                      ) : (
                        <button
                          type="button"
                          className="secondary-btn admin-btn-activate"
                          disabled={busy}
                          onClick={() => toggleStatus(u, 'ACTIVE')}
                        >
                          Mở khoá
                        </button>
                      )}
                    </>
                  )}
                </div>
              </div>
            )
          })}
        </div>
      )}

      {data && (
        <div className="admin-actions">
          <button
            type="button"
            className="secondary-btn"
            disabled={loading || page === 0}
            onClick={() => setPage(p => Math.max(0, p - 1))}
          >
            ← Trước
          </button>
          <span className="subnote">
            Trang {data.totalPages ? data.page + 1 : 0} / {data.totalPages} ({data.totalItems} tài khoản)
          </span>
          <button
            type="button"
            className="secondary-btn"
            disabled={loading || page + 1 >= data.totalPages}
            onClick={() => setPage(p => p + 1)}
          >
            Sau →
          </button>
        </div>
      )}
    </div>
  )
}

/* ================================================================
   NHÓM 4 — QUẢN LÝ ĐƠN HÀNG (Lọc trạng thái, phân trang, chi tiết sâu)
   ================================================================ */
export function AdminOrdersPanel({
  base,
  auth,
  busy,
  run,
  onSuccess,
}: {
  base: string
  auth: AuthResult
  busy: boolean
  run: (fn: () => Promise<void>) => Promise<void>
  onSuccess: (msg: string) => void
}) {
  const [statusFilter, setStatusFilter] = useState<string>('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<AdminOrderPage | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')

  const [selectedOrder, setSelectedOrder] = useState<AdminOrder | null>(null)
  const [selectedPayment, setSelectedPayment] = useState<AdminPaymentDetail | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    setLoadError('')
    try {
      const params = new URLSearchParams({ page: String(page), size: '10' })
      if (statusFilter) params.set('status', statusFilter)
      const res = await protectedApi<AdminOrderPage>(base, `orders/admin?${params.toString()}`, auth)
      setData(res)
    } catch (e) {
      setLoadError(e instanceof Error ? e.message : 'Không tải được danh sách đơn hàng.')
    } finally {
      setLoading(false)
    }
  }, [base, auth, page, statusFilter])

  useEffect(() => {
    void load()
  }, [load])

  const openDetail = async (orderId: string) => {
    setDetailLoading(true)
    setSelectedPayment(null)
    try {
      const [detail, paymentRes] = await Promise.all([
        protectedApi<AdminOrder>(base, `orders/admin/${orderId}`, auth),
        authenticatedFetch(`${base}/api/v1/payments/admin/orders/${orderId}`, {
          headers: { Authorization: `Bearer ${auth.accessToken}` },
        }).catch(() => null),
      ])
      setSelectedOrder(detail)
      if (paymentRes && paymentRes.status === 200) {
        setSelectedPayment((await paymentRes.json()) as AdminPaymentDetail)
      }
    } catch {
      // Fallback to already-loaded row if present
      const existing = data?.items.find(o => o.orderId === orderId) ?? null
      setSelectedOrder(existing)
    } finally {
      setDetailLoading(false)
    }
  }

  useEffect(() => {
    if (!selectedOrder) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setSelectedOrder(null)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [selectedOrder])

  const actOnOrder = (id: string, type: 'confirm' | 'cancel') =>
    void run(async () => {
      await protectedApi(base, `orders/${id}/${type}`, auth, 'POST')
      await load()
      window.dispatchEvent(new Event('relic-stock-refresh'))
      if (selectedOrder?.orderId === id) {
        await openDetail(id)
      }
      onSuccess(type === 'confirm' ? 'Đã xác nhận đơn hàng và trừ tồn kho.' : 'Đã hủy đơn hàng và hoàn trả giữ chỗ.')
    })

  return (
    <div className="panel">
      <div className="admin-filter-bar">
        <div className="admin-pill-group">
          {[
            { value: '', label: 'Tất cả' },
            { value: 'PENDING_CONFIRMATION', label: 'Chờ xác nhận' },
            { value: 'CONFIRMED', label: 'Đã xác nhận' },
            { value: 'CANCELLED', label: 'Đã hủy' },
          ].map(tab => (
            <button
              key={tab.value || 'ALL'}
              type="button"
              className={`admin-pill${statusFilter === tab.value ? ' is-active' : ''}`}
              onClick={() => { setStatusFilter(tab.value); setPage(0) }}
            >
              {tab.label}
            </button>
          ))}
        </div>
        <button type="button" className="secondary-btn" disabled={loading} onClick={() => void load()}>
          {loading ? 'Đang tải…' : 'Làm mới ↻'}
        </button>
      </div>

      {loadError && <p role="alert" className="flash failure">{loadError}</p>}

      {loading && !data ? (
        <p className="subnote">Đang tải đơn hàng…</p>
      ) : !data?.items.length ? (
        <p className="subnote">Không có đơn hàng nào khớp bộ lọc.</p>
      ) : (
        <div className="data-table">
          {data.items.map(o => (
            <div className="line-item admin-list-row" key={o.orderId}>
              <div className="admin-list-main">
                <div className="admin-list-title">
                  <h3>#{o.orderId.slice(0, 8).toUpperCase()}</h3>
                  <span className={`admin-badge ${orderStatusTone(o.status)}`}>{orderStatusLabel(o.status)}</span>
                  <span className={`admin-badge ${o.onlinePaymentStarted ? 'is-info' : 'is-muted'}`}>
                    {o.onlinePaymentStarted ? 'VNPay' : 'VietQR / Thủ công'}
                  </span>
                </div>
                <small>
                  Người mua: <b>{o.buyerEmail || o.buyerId}</b> · {o.items.reduce((acc, it) => acc + it.quantity, 0)} vật phẩm ·{' '}
                  {fmtTime(o.createdAt)}
                </small>
              </div>

              <div className="admin-row-end">
                <strong>{money(o.subtotal, o.currency)}</strong>
                <div className="admin-inline-actions">
                  <button
                    type="button"
                    className="secondary-btn"
                    disabled={detailLoading}
                    onClick={() => void openDetail(o.orderId)}
                  >
                    Chi tiết
                  </button>
                  {o.status === 'PENDING_CONFIRMATION' && !o.onlinePaymentStarted && (
                    <>
                      <button
                        type="button"
                        className="secondary-btn admin-btn-activate"
                        disabled={busy}
                        onClick={() => actOnOrder(o.orderId, 'confirm')}
                      >
                        Xác nhận
                      </button>
                      <button
                        type="button"
                        className="text-btn"
                        disabled={busy}
                        onClick={() => actOnOrder(o.orderId, 'cancel')}
                      >
                        Hủy
                      </button>
                    </>
                  )}
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {data && (
        <div className="admin-actions">
          <button
            type="button"
            className="secondary-btn"
            disabled={loading || page === 0}
            onClick={() => setPage(p => Math.max(0, p - 1))}
          >
            ← Trước
          </button>
          <span className="subnote">
            Trang {data.totalPages ? data.page + 1 : 0} / {data.totalPages} ({data.totalItems} đơn hàng)
          </span>
          <button
            type="button"
            className="secondary-btn"
            disabled={loading || page + 1 >= data.totalPages}
            onClick={() => setPage(p => p + 1)}
          >
            Sau →
          </button>
        </div>
      )}

      {selectedOrder && createPortal(
        <div
          className="admin-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label={`Chi tiết đơn hàng ${selectedOrder.orderId}`}
          onClick={() => setSelectedOrder(null)}
        >
          <div className="admin-modal panel" onClick={e => e.stopPropagation()}>
            <div className="admin-card-head">
              <div>
                <p className="eyebrow">ORDER DETAIL · VERSION {selectedOrder.version}</p>
                <h2>Đơn #{selectedOrder.orderId.slice(0, 8).toUpperCase()}</h2>
              </div>
              <button
                type="button"
                className="secondary-btn"
                aria-label="Đóng chi tiết đơn hàng"
                onClick={() => setSelectedOrder(null)}
              >
                Đóng ×
              </button>
            </div>

            <div className="admin-detail-grid">
              <div className="admin-detail-box">
                <span className="admin-kpi-label">NGƯỜI MUA</span>
                <strong>{selectedOrder.buyerEmail || 'Không rõ email'}</strong>
                <small className="subnote">Buyer ID: <code>{selectedOrder.buyerId}</code></small>
                <small className="subnote">Order ID: <code>{selectedOrder.orderId}</code></small>
              </div>
              <div className="admin-detail-box">
                <span className="admin-kpi-label">TRẠNG THÁI & TỔNG TIỀN</span>
                <div className="admin-list-title">
                  <span className={`admin-badge ${orderStatusTone(selectedOrder.status)}`}>
                    {orderStatusLabel(selectedOrder.status)}
                  </span>
                  <strong>{money(selectedOrder.subtotal, selectedOrder.currency)}</strong>
                </div>
                <small className="subnote">Hạn giữ chỗ: {fmtTime(selectedOrder.reservationExpiresAt)}</small>
              </div>
            </div>

            <div className="admin-detail-section">
              <span className="admin-kpi-label">VẬT PHẨM TRONG ĐƠN ({selectedOrder.items.length})</span>
              <div className="data-table">
                {selectedOrder.items.map(it => (
                  <div className="line-item" key={it.productId}>
                    <div>
                      <b>{it.name}</b>
                      <small>
                        <code>{it.slug}</code> · {money(it.unitPrice, it.currency)} × {it.quantity}
                      </small>
                    </div>
                    <strong>{money(it.lineTotal, it.currency)}</strong>
                  </div>
                ))}
              </div>
            </div>

            <div className="admin-detail-grid">
              <div className="admin-detail-box">
                <span className="admin-kpi-label">TIMELINE TRẠNG THÁI</span>
                <ul className="admin-timeline">
                  <li className="is-done">
                    <b>Tạo đơn & giữ chỗ</b>
                    <small>{fmtTime(selectedOrder.createdAt)}</small>
                  </li>
                  {selectedOrder.onlinePaymentStarted && (
                    <li className="is-done">
                      <b>Khởi tạo thanh toán VNPay</b>
                      <small>{selectedPayment ? fmtTime(selectedPayment.createdAt) : 'Đã gửi sang cổng VNPay'}</small>
                    </li>
                  )}
                  {selectedOrder.confirmedAt && (
                    <li className="is-done">
                      <b>Đã xác nhận & trừ tồn kho</b>
                      <small>{fmtTime(selectedOrder.confirmedAt)}</small>
                    </li>
                  )}
                  {selectedOrder.cancelledAt && (
                    <li className="is-cancelled">
                      <b>Đã hủy & nhả giữ chỗ</b>
                      <small>{fmtTime(selectedOrder.cancelledAt)}</small>
                    </li>
                  )}
                  {!selectedOrder.confirmedAt && !selectedOrder.cancelledAt && (
                    <li>
                      <b>Đang chờ hoàn tất</b>
                      <small>Hạn giữ chỗ đến {fmtTime(selectedOrder.reservationExpiresAt)}</small>
                    </li>
                  )}
                </ul>
              </div>

              <div className="admin-detail-box">
                <span className="admin-kpi-label">THANH TOÁN</span>
                {selectedPayment ? (
                  <div className="admin-payment-meta">
                    <div>
                      <span>Cổng:</span> <b>VNPay Sandbox</b>
                    </div>
                    <div>
                      <span>Trạng thái:</span>{' '}
                      <span
                        className={`admin-badge ${
                          selectedPayment.status === 'SUCCEEDED'
                            ? 'is-success'
                            : selectedPayment.status === 'FAILED'
                            ? 'is-danger'
                            : 'is-warning'
                        }`}
                      >
                        {selectedPayment.status}
                      </span>
                    </div>
                    <div><span>Mã tham chiếu:</span> <code>{selectedPayment.txnRef}</code></div>
                    <div><span>Số tiền:</span> <b>{money(selectedPayment.amountVnd, 'VND')}</b></div>
                    {selectedPayment.providerTransactionNo && (
                      <div><span>Mã GD VNPay:</span> <code>{selectedPayment.providerTransactionNo}</code></div>
                    )}
                    {selectedPayment.responseCode && (
                      <div><span>Mã phản hồi:</span> <code>{selectedPayment.responseCode}</code></div>
                    )}
                    <div><span>Chốt lúc:</span> <span>{fmtTime(selectedPayment.settledAt)}</span></div>
                  </div>
                ) : (
                  <div className="admin-payment-meta">
                    <div><span>Phương thức:</span> <b>VietQR / Xác nhận thủ công</b></div>
                    <p className="subnote">
                      Đơn chưa khởi tạo giao dịch VNPay. Quản trị viên có thể xác nhận hoặc hủy đơn nếu còn ở trạng thái Chờ xác nhận.
                    </p>
                  </div>
                )}
              </div>
            </div>

            {selectedOrder.status === 'PENDING_CONFIRMATION' && !selectedOrder.onlinePaymentStarted && (
              <div className="admin-modal-footer">
                <button
                  type="button"
                  className="secondary-btn admin-btn-danger"
                  disabled={busy}
                  onClick={() => actOnOrder(selectedOrder.orderId, 'cancel')}
                >
                  Hủy đơn hàng
                </button>
                <button
                  type="button"
                  className="primary-btn"
                  disabled={busy}
                  onClick={() => actOnOrder(selectedOrder.orderId, 'confirm')}
                >
                  Xác nhận đơn & trừ kho →
                </button>
              </div>
            )}
          </div>
        </div>,
        document.body
      )}
    </div>
  )
}
