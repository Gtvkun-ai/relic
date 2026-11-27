import { useState, type FormEvent } from 'react'
import type { AuthResult } from './auth'
import { downloadReport } from './report-download'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
type Drop = { id: string; name: string; status: string }
// Dùng múi giờ nghiệp vụ Việt Nam, không phụ thuộc giờ hệ điều hành.
const today = () => {
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(new Date())
  const part = (type: string) => parts.find(p => p.type === type)?.value ?? ''
  return `${part('year')}-${part('month')}-${part('day')}`
}

export function AdminReportsPanel({ auth, drops }: { auth: AuthResult; drops: Drop[] }) {
  const [from, setFrom] = useState(() => today().slice(0, 7) + '-01')
  const [to, setTo] = useState(today)
  const [drop, setDrop] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function run(path: string, name: string) {
    setBusy(true); setError('')
    try { await downloadReport(base, path, auth, name) }
    catch (e) { setError(e instanceof Error ? e.message : 'Không thể xuất báo cáo.') }
    finally { setBusy(false) }
  }
  function revenue(e: FormEvent) {
    e.preventDefault()
    if (from > to || (Date.parse(to) - Date.parse(from)) / 86400000 > 365) { setError('Chọn khoảng ngày hợp lệ, tối đa 366 ngày.'); return }
    void run(`admin/reports/revenue/pdf?${new URLSearchParams({ from, to })}`, `relic-revenue-${from}-${to}.pdf`)
  }
  function performance(e: FormEvent) {
    e.preventDefault()
    if (drop) void run(`admin/reports/drops/${encodeURIComponent(drop)}/pdf`, `relic-drop-${drop}.pdf`)
  }
  return <div>
    {error && <p role="alert" className="panel">{error}</p>}
    <div className="admin-grid">
      <form className="panel auth-form" onSubmit={revenue}>
        <p className="eyebrow">JASPERREPORTS / SALES</p><h2>Giá trị đơn hàng</h2>
        <p>Thống kê theo ngày xác nhận (UTC+7) và tiền tệ. Không phải tiền thực thu hoặc lợi nhuận.</p>
        <label>Từ ngày<input type="date" required value={from} onChange={e => setFrom(e.target.value)}/></label>
        <label>Đến ngày<input type="date" required min={from} value={to} onChange={e => setTo(e.target.value)}/></label>
        <button className="primary-btn full" disabled={busy}>{busy ? 'ĐANG XUẤT…' : 'TẢI BÁO CÁO PDF'}</button>
      </form>
      <form className="panel auth-form" onSubmit={performance}>
        <p className="eyebrow">JASPERREPORTS / DROP</p><h2>Hiệu suất mở bán</h2>
        <p>Số bản đã bán, tỷ lệ so với giới hạn, chứng nhận đã cấp và giá trị dòng hàng.</p>
        <label>Chọn Drop<select required value={drop} onChange={e => setDrop(e.target.value)}><option value="">-- Chọn đợt mở bán --</option>{drops.map(d => <option key={d.id} value={d.id}>{d.name} ({d.status})</option>)}</select></label>
        {!drops.length && <p>Chưa có Drop. Tạo tại <a href="#/admin/drops">Quản lý Drop</a>.</p>}
        <button className="primary-btn full" disabled={busy || !drop}>TẢI HIỆU SUẤT PDF</button>
      </form>
    </div>
  </div>
}
