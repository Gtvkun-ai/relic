import { useEffect, useState } from 'react'
import { authenticatedFetch, type AuthResult } from './auth'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
const size = 10
const query = `query CatalogDashboard($page: Int!, $collectionPage: Int!, $dropPage: Int!, $size: Int!, $status: CatalogStatus) {
  catalogSummary { products activeProducts archivedProducts collections drops }
  adminProducts(page: $page, size: $size, status: $status) {
    totalItems totalPages page
    items { id name price currency status editionSize collection { name } drop { name status } }
  }
  adminCollections(page: $collectionPage, size: $size) { totalItems totalPages page items { id name slug active } }
  adminDrops(page: $dropPage, size: $size) { totalItems totalPages page items { id name status editionSize perAccountLimit opensAt closesAt } }
}`
type Page<T> = { totalItems: string; totalPages: number; page: number; items: T[] }
type Product = { id: string; name: string; price: string; currency: string; status: string; editionSize: number | null; collection: { name: string } | null; drop: { name: string; status: string } | null }
type Collection = { id: string; name: string; slug: string; active: boolean }
type Drop = { id: string; name: string; status: string; editionSize: number; perAccountLimit: number; opensAt: string; closesAt: string }
type Dashboard = { catalogSummary: { products: string; activeProducts: string; archivedProducts: string; collections: string; drops: string }; adminProducts: Page<Product>; adminCollections: Page<Collection>; adminDrops: Page<Drop> }
type GraphqlResult = { data?: Dashboard; errors?: { message: string }[] }

function Pager({ value, onChange }: { value: Page<unknown>; onChange: (n: number) => void }) {
  return <div className="admin-actions"><button className="secondary-btn" disabled={value.page === 0} onClick={() => onChange(value.page - 1)}>← Trước</button><span>Trang {value.totalPages === 0 ? 0 : value.page + 1}/{value.totalPages} · {value.totalItems} mục</span><button className="secondary-btn" disabled={value.page + 1 >= value.totalPages} onClick={() => onChange(value.page + 1)}>Sau →</button></div>
}

/** Dashboard đọc GraphQL; thao tác ghi vẫn dùng các màn REST hiện có. */
export function AdminCatalogGraphqlPanel({ auth }: { auth: AuthResult }) {
  const [page, setPage] = useState(0)
  const [collectionPage, setCollectionPage] = useState(0)
  const [dropPage, setDropPage] = useState(0)
  const [status, setStatus] = useState('')
  const [revision, setRevision] = useState(0)
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  useEffect(() => {
    const controller = new AbortController()
    // GraphQL có thể trả HTTP 200 cùng errors; phải kiểm tra cả hai lớp lỗi.
    async function load() {
      setLoading(true); setError(''); setData(null)
      try {
        const response = await authenticatedFetch(`${base}/api/v1/admin/graphql`, {
          method: 'POST', signal: controller.signal, cache: 'no-store',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.accessToken}` },
          body: JSON.stringify({ query, variables: { page, collectionPage, dropPage, size, status: status || null } }),
        })
        if (!response.ok) throw new Error(`GraphQL HTTP ${response.status}`)
        const result = await response.json() as GraphqlResult
        if (result.errors?.length || !result.data) throw new Error(result.errors?.map(e => e.message).join('; ') || 'Không có dữ liệu GraphQL')
        if (!controller.signal.aborted) setData(result.data)
      } catch (e) {
        if (!controller.signal.aborted) setError(e instanceof Error ? e.message : 'Không tải được Dashboard')
      } finally { if (!controller.signal.aborted) setLoading(false) }
    }
    void load()
    return () => controller.abort()
  }, [auth.accessToken, page, collectionPage, dropPage, status, revision])
  return <div className="panel"><div className="admin-actions"><button className="secondary-btn" onClick={() => setRevision(r => r + 1)}>Làm mới ↻</button><a href="#/admin/products">Quản lý sản phẩm ↗</a><a href="#/admin/drops">Quản lý Drop ↗</a></div>
    <label>Trạng thái sản phẩm <select value={status} onChange={e => { setStatus(e.target.value); setPage(0) }}><option value="">Tất cả</option><option value="ACTIVE">Đang bán</option><option value="DRAFT">Nháp</option><option value="ARCHIVED">Lưu trữ</option></select></label>
    {loading && <p role="status">Đang tải dữ liệu GraphQL…</p>}{error && <p role="alert">{error}</p>}
    {data && <><h2>Tổng quan Catalog</h2><p>{data.catalogSummary.products} sản phẩm · {data.catalogSummary.activeProducts} đang bán · {data.catalogSummary.archivedProducts} lưu trữ · {data.catalogSummary.collections} bộ sưu tập · {data.catalogSummary.drops} Drop</p>
      <h2>Sản phẩm và quan hệ</h2>{!data.adminProducts.items.length && <p>Không có sản phẩm.</p>}{data.adminProducts.items.map(p => <article className="line-item" key={p.id}><div><strong>{p.name}</strong><small>{p.collection?.name ?? 'Chưa có bộ sưu tập'} · {p.drop ? `${p.drop.name} (${p.drop.status})` : 'Chưa có Drop'}</small><small>{p.status} · {p.editionSize ?? '—'} bản</small></div><span>{p.price} {p.currency}</span></article>)}<Pager value={data.adminProducts} onChange={setPage}/>
      <h2>Bộ sưu tập</h2>{!data.adminCollections.items.length && <p>Không có bộ sưu tập.</p>}{data.adminCollections.items.map(c => <article className="line-item" key={c.id}><strong>{c.name}</strong><small>{c.slug} · {c.active ? 'Hoạt động' : 'Ẩn'}</small></article>)}<Pager value={data.adminCollections} onChange={setCollectionPage}/>
      <h2>Đợt mở bán</h2>{!data.adminDrops.items.length && <p>Chưa có Drop.</p>}{data.adminDrops.items.map(d => <article className="line-item" key={d.id}><div><strong>{d.name}</strong><small>{d.editionSize} bản · tối đa {d.perAccountLimit}/tài khoản</small><small>{new Date(d.opensAt).toLocaleString('vi-VN')} – {new Date(d.closesAt).toLocaleString('vi-VN')}</small></div><span>{d.status}</span></article>)}<Pager value={data.adminDrops} onChange={setDropPage}/>
    </>}
    <small>Spring GraphQL · Một HTTP request mỗi lần tải; không truy cập trực tiếp entity hoặc dữ liệu thanh toán.</small>
  </div>
}
