import { useState, type FormEvent } from 'react'
import { authenticatedFetch, type AuthResult } from './auth'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
type Candidate = { id: string; slug: string; name: string; price: number; currency: string; limitedEdition: boolean; editionSize: number | null }
type Result = { mode: 'AI' | 'FILTER' | 'NO_MATCH' | 'NEED_CONTEXT'; products: Candidate[] }

// V17: chỉ render dữ liệu đã được Core xác thực; không render HTML hay giá do model sinh.
export function CollectorAssistantPanel({ auth }: { auth: AuthResult | null }) {
  const [preference, setPreference] = useState('')
  const [budget, setBudget] = useState('')
  const [limitedOnly, setLimitedOnly] = useState(true)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<Result | null>(null)
  const [error, setError] = useState('')
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!auth || busy || !preference.trim()) return
    setBusy(true); setError(''); setResult(null)
    try {
      const response = await authenticatedFetch(`${base}/api/v1/assistant/recommend`, {
        method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.accessToken}` },
        body: JSON.stringify({ preference: preference.trim(), maxBudget: budget ? Number(budget) : null, limitedOnly }),
        signal: AbortSignal.timeout(16000),
      })
      if (!response.ok) throw new Error(`HTTP ${response.status}`)
      setResult(await response.json() as Result)
    } catch { setError('Chưa tải được gợi ý. Bạn vẫn có thể tìm sản phẩm trong Catalog.') }
    finally { setBusy(false) }
  }
  return <section className="section">
    <div className="section-title"><div><p className="eyebrow">03 / PRIVATE CONCIERGE</p><h2>Cố vấn sưu tầm riêng.</h2></div></div>
    {!auth ? <div className="vault-invite-card">
      <div>
        <h3>Đặc quyền Thành viên RELIC</h3>
        <p>Đăng nhập để mở khóa chuyên gia AI tư vấn các ấn bản giới hạn phù hợp với phong cách trưng bày và ngân sách sưu tầm của bạn.</p>
      </div>
      <a className="primary-btn" href="#/login">ĐĂNG NHẬP MỞ KHÓA <span>↗</span></a>
    </div> : <form className="panel collector-form" onSubmit={submit}>
      <label htmlFor="collector-preference">Bạn thích vật phẩm phong cách nào?</label>
      <textarea id="collector-preference" rows={3} maxLength={500} required value={preference} onChange={e => setPreference(e.target.value)} placeholder="Ví dụ: Vật phẩm mặt trăng, tối giản, dùng để trang trí bàn học" />
      <label htmlFor="collector-budget">Ngân sách tối đa (VND, không bắt buộc)</label>
      <input id="collector-budget" type="number" min="1" max="1000000000000" step="1" value={budget} onChange={e => setBudget(e.target.value)} placeholder="2000000" />
      <label><input type="checkbox" checked={limitedOnly} onChange={e => setLimitedOnly(e.target.checked)} /> Chỉ phiên bản giới hạn</label>
      <p className="subnote">Sở thích có thể được gửi tới nhà cung cấp AI. Không nhập thông tin cá nhân, mật khẩu hoặc dữ liệu thanh toán.</p>
      <button className="primary-btn" disabled={busy || !preference.trim()}>{busy ? 'ĐANG TÌM…' : 'GỢI Ý SẢN PHẨM'}</button>
      {error && <p role="alert">{error}</p>}
      {result && <div aria-live="polite">
        <p>{result.mode === 'AI' ? 'Gợi ý theo sở thích bằng Spring AI.' : result.mode === 'FILTER' ? 'Đang dùng bộ lọc Catalog (AI chưa khả dụng). Xếp hạng theo mức khớp tên, mô tả và bộ sưu tập.' : result.mode === 'NEED_CONTEXT' ? 'Hãy thêm chủ đề hoặc nhân vật bạn yêu thích để nhận gợi ý phù hợp.' : 'Không có sản phẩm khớp với chủ đề này.'}</p>
        {result.mode === 'AI' && result.products.length === 0 && <p>AI không tìm được ứng viên phù hợp. Hãy thử thay đổi sở thích.</p>}
        {result.products.map(p => <div className="line-item" key={p.id}><div><h3><a href={`#/product/${p.slug}`}>{p.name} ↗</a></h3><small>{p.limitedEdition ? `Phiên bản giới hạn · ${p.editionSize ?? '—'} bản phát hành` : 'Phiên bản thường'}</small></div><strong>{new Intl.NumberFormat('vi-VN', { style: 'currency', currency: p.currency }).format(p.price)}</strong></div>)}
        <p className="subnote">Giá tại thời điểm truy vấn. Kiểm tra tồn kho, lịch Drop và giá cuối cùng trước khi đặt hàng.</p>
      </div>}
    </form>}
  </section>
}
