import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { protectedApi } from './api-payment'
import type { AuthResult } from './auth'
import { downloadReport } from './report-download'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
type Notice = { id: string; orderId: string; type: string; occurredAt: string; read: boolean }
type Certificate = { token: string; orderId: string; productName: string; serialNumber: string; issuedAt: string }
type Product = { id: string; name: string; status: string; editionSize: number }
type Drop = { id: string; name: string; status: string; productId: string; editionSize: number; perAccountLimit: number }
const labels: Record<string, string> = {
  ORDER_PLACED: 'RELIC đã tiếp nhận đơn hàng',
  ORDER_CONFIRMED: 'Đơn hàng đã được xác nhận',
  ORDER_CANCELLED: 'Đơn hàng đã hủy',
}
const errorText = (e: unknown) => e instanceof Error ? e.message : 'Không thực hiện được yêu cầu.'

// Poll nhẹ số thông báo chưa đọc; dừng khi component unmount hoặc đăng xuất.
export function NoticeLink({ auth }: { auth: AuthResult }) {
  const [count, setCount] = useState<number | null>(null)
  useEffect(() => {
    let active = true
    const refresh = () => { void protectedApi<{ unread: number }>(base, 'me/notices/unread', auth)
      .then(r => { if (active) setCount(r.unread) }).catch(() => { if (active) setCount(null) }) }
    refresh()
    const timer = window.setInterval(refresh, 15000)
    window.addEventListener('relic-notice-read', refresh)
    return () => { active = false; window.clearInterval(timer); window.removeEventListener('relic-notice-read', refresh) }
  }, [auth])
  return <a href="#/notices">Thông báo{count !== null && count > 0 && <b> {count}</b>}</a>
}

export function NoticePanel({ auth }: { auth: AuthResult }) {
  const [items, setItems] = useState<Notice[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [pending, setPending] = useState<string | null>(null)
  const load = useCallback(async () => {
    setLoading(true); setError('')
    try { setItems(await protectedApi<Notice[]>(base, 'me/notices', auth)) }
    catch (e) { setError(errorText(e)) }
    finally { setLoading(false) }
  }, [auth])
  useEffect(() => { void load() }, [load])
  async function read(id: string) {
    setPending(id); setError('')
    try {
      const updated = await protectedApi<Notice>(base, `me/notices/${id}/read`, auth, 'PATCH')
      setItems(old => old.map(n => n.id === id ? updated : n))
      window.dispatchEvent(new Event('relic-notice-read'))
    } catch (e) { setError(errorText(e)) } finally { setPending(null) }
  }
  return <div className="panel"><button className="secondary-btn" disabled={loading || pending !== null} onClick={() => void load()}>Làm mới ↻</button>
    {error && <p role="alert">{error}</p>}{loading ? <p>Đang tải thông báo…</p> : !items.length ? <p>Chưa có thông báo. Sự kiện đơn hàng sẽ xuất hiện sau khi xử lý bất đồng bộ.</p> : items.map(n => <article key={n.id} className="line-item"><div><small>{n.read ? 'Đã đọc' : '● CHƯA ĐỌC'} · {new Date(n.occurredAt).toLocaleString('vi-VN')}</small><h3>{labels[n.type] ?? n.type}</h3><a href={`#/order/${n.orderId}`}>Xem đơn hàng #{n.orderId.slice(0, 8)} ↗</a>{n.type === 'ORDER_CONFIRMED' && <p><a href="#/certificates">Xem chứng nhận sưu tầm (nếu có) ↗</a></p>}</div>{!n.read && <button className="secondary-btn" disabled={pending !== null} onClick={() => void read(n.id)}>Đánh dấu đã đọc</button>}</article>)}
    <small>Hiển thị tối đa 100 thông báo gần nhất.</small></div>
}

export function CertificatePanel({ auth }: { auth: AuthResult }) {
  const [items, setItems] = useState<Certificate[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [downloading, setDownloading] = useState<string | null>(null)
  async function pdf(c: Certificate) {
    setDownloading(c.token); setError('')
    try { await downloadReport(base, `me/certificates/${encodeURIComponent(c.token)}/pdf`, auth, `relic-certificate-${c.serialNumber.replaceAll('/', '-')}.pdf`) }
    catch (e) { setError(errorText(e)) } finally { setDownloading(null) }
  }
  const load = useCallback(async () => {
    setLoading(true); setError('')
    try { setItems(await protectedApi<Certificate[]>(base, 'me/certificates', auth)) }
    catch (e) { setError(errorText(e)) } finally { setLoading(false) }
  }, [auth])
  useEffect(() => { void load() }, [load])
  return <div className="panel"><button className="secondary-btn" disabled={loading} onClick={() => void load()}>Làm mới ↻</button>
    {error && <p role="alert">{error}</p>}{loading ? <p>Đang tải chứng nhận…</p> : !items.length ? <p>Chưa có chứng nhận. RELIC cấp một serial cho mỗi vật phẩm giới hạn khi đơn hàng được xác nhận.</p> : items.map(c => <article className="line-item" key={c.token}><div><small>RELIC / CERTIFICATE OF AUTHENTICITY</small><h3>{c.productName}</h3><p>Serial: <strong>{c.serialNumber}</strong></p><small>{new Date(c.issuedAt).toLocaleString('vi-VN')}</small><p><a href={`#/order/${c.orderId}`}>Xem đơn hàng ↗</a></p></div><div className="admin-actions"><button className="primary-btn" disabled={downloading !== null} onClick={() => void pdf(c)}>{downloading === c.token ? 'Đang tải…' : 'Tải PDF'}</button><a className="secondary-btn" target="_blank" rel="noreferrer" href={`${base}/api/v1/certificates/${encodeURIComponent(c.token)}`}>Xác minh ↗</a></div></article>)}
    <small>Tải PDF chứng nhận bằng JasperReports. Chỉ chủ sở hữu được tải; mã xác minh vẫn tra cứu công khai.</small></div>
}

export function AdminDropPanel({ auth, products, drops, onCreated }: { auth: AuthResult; products: Product[]; drops: Drop[]; onCreated: () => Promise<void> }) {
  const [productId, setProductId] = useState('')
  const [name, setName] = useState('')
  const [slug, setSlug] = useState('')
  const [description, setDescription] = useState('')
  const [limit, setLimit] = useState(1)
  const [opens, setOpens] = useState('')
  const [closes, setCloses] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const candidates = products.filter(p => p.status === 'ACTIVE' && p.editionSize > 0 && !drops.some(d => d.productId === p.id))
  const chosen = candidates.find(p => p.id === productId)
  async function create(e: FormEvent) {
    e.preventDefault(); setError(''); setMessage('')
    if (!chosen || !opens || !closes || new Date(opens) >= new Date(closes)) { setError('Chọn sản phẩm và thời gian mở/đóng hợp lệ.'); return }
    setBusy(true)
    try {
      // datetime-local hiển thị giờ máy người dùng; gửi ISO UTC để backend so sánh Instant.
      await protectedApi<Drop>(base, 'admin/drops', auth, 'POST', { productId, name, slug, description, editionSize: chosen.editionSize, perAccountLimit: limit, opensAt: new Date(opens).toISOString(), closesAt: new Date(closes).toISOString() })
      setMessage('Đã tạo Drop.'); setProductId(''); setName(''); setSlug(''); setDescription(''); setLimit(1)
      await onCreated()
    } catch (e) { setError(errorText(e)) } finally { setBusy(false) }
  }
  return <div className="admin-grid"><form className="panel auth-form" onSubmit={create}><h2>Tạo Drop giới hạn</h2><label>Sản phẩm<select required value={productId} onChange={e => setProductId(e.target.value)}><option value="">Chọn sản phẩm</option>{candidates.map(p => <option key={p.id} value={p.id}>{p.name} ({p.editionSize} bản)</option>)}</select></label><label>Tên Drop<input required maxLength={220} value={name} onChange={e => setName(e.target.value)}/></label><label>Slug<input required maxLength={140} value={slug} onChange={e => setSlug(e.target.value)}/></label><label>Mô tả<textarea value={description} onChange={e => setDescription(e.target.value)}/></label><label>Giới hạn mỗi tài khoản<input required type="number" min={1} max={chosen?.editionSize ?? 1} value={limit} onChange={e => setLimit(Number(e.target.value))}/></label><label>Mở bán<input required type="datetime-local" value={opens} onChange={e => setOpens(e.target.value)}/></label><label>Kết thúc<input required type="datetime-local" value={closes} onChange={e => setCloses(e.target.value)}/></label>{error && <p role="alert">{error}</p>}{message && <p role="status">{message}</p>}<button className="primary-btn full" disabled={busy || !chosen}>TẠO DROP</button></form><div className="panel"><h2>Drop hiện có</h2>{!drops.length && <p>Chưa có Drop.</p>}{drops.map(d => <div className="line-item" key={d.id}><div><strong>{d.name}</strong><small>{d.editionSize} bản · tối đa {d.perAccountLimit}/tài khoản</small></div><span>{d.status}</span></div>)}</div></div>
}
