import { useEffect, useState } from 'react'
import { authenticatedFetch, type AuthResult } from './auth'

const base = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'
type Sort = 'TRENDING' | 'BEST_SELLING'
type Ranked = { productId: string; slug: string; name: string; views: number; confirmedUnits: number; score: number }
type Dashboard = { from: string; to: string; views: number; confirmedUnits: number; pendingEvents: number; rejectedRecords: number; collectionEnabled: boolean; top: Ranked[] }

// Chỉ phát telemetry khi CUSTOMER thực sự mở trang chi tiết; không chặn giao diện nếu analytics lỗi.
export function useProductView(productId: string | undefined, auth: AuthResult | null) {
  const token = auth?.account.roles.includes('CUSTOMER') ? auth.accessToken : undefined
  useEffect(() => {
    if (!productId || !token) return
    const controller = new AbortController()
    void authenticatedFetch(`${base}/api/v1/analytics/views/${productId}`, {
      method: 'POST', headers: { Authorization: `Bearer ${token}` }, signal: controller.signal,
    }).catch(() => { /* Analytics không ảnh hưởng trải nghiệm mua hàng. */ })
    return () => controller.abort()
  }, [productId, token])
}

export function TrendingPanel() {
  const [sort, setSort] = useState<Sort>('BEST_SELLING')
  const [result, setResult] = useState<{ sort: Sort; items: Ranked[]; error: boolean } | null>(null)
  const [refresh, setRefresh] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    void authenticatedFetch(`${base}/api/v1/analytics/trending?sort=${sort}&limit=8`, { signal: controller.signal })
      .then(response => { if (!response.ok) throw new Error(`HTTP ${response.status}`); return response.json() as Promise<Ranked[]> })
      .then(items => { if (!controller.signal.aborted) setResult({ sort, items, error: false }) })
      .catch(() => { if (!controller.signal.aborted) setResult({ sort, items: [], error: true }) })
    return () => controller.abort()
  }, [sort, refresh])
  const current = result?.sort === sort ? result : null
  return <section className="section">
    <div className="section-title"><div><p className="eyebrow">02 / ARCHIVE PULSE</p><h2>Đang được săn đón.</h2></div><a href="#/catalog">XEM TẤT CẢ →</a></div>
    <div className="account-actions" style={{ marginTop: 0, marginBottom: 16 }}>
      <button className={sort === 'BEST_SELLING' ? 'primary-btn' : 'secondary-btn'} aria-pressed={sort === 'BEST_SELLING'} onClick={() => setSort('BEST_SELLING')}>BÁN CHẠY NHẤT</button>
      <button className={sort === 'TRENDING' ? 'primary-btn' : 'secondary-btn'} aria-pressed={sort === 'TRENDING'} onClick={() => setSort('TRENDING')}>THỊNH HÀNH</button>
      <button className="secondary-btn" onClick={() => setRefresh(n => n + 1)}>LÀM MỚI ↻</button>
    </div>
    <p className="subnote">Ghi nhận trong 7 ngày gần nhất từ các tài khoản sưu tầm đã xác thực.</p>
    {!current ? <div className="vault-invite-card"><div><h3>Đang tổng hợp dữ liệu phòng lưu trữ…</h3><p>Hệ thống đang đọc bảng xếp hạng các ấn bản được quan tâm nhất tuần qua.</p></div></div>
      : current.error ? <div className="vault-invite-card"><div><h3>Tạm thời gián đoạn thống kê</h3><p>Bạn vẫn có thể khám phá và đặt mua các ấn bản giới hạn bình thường.</p></div><a className="secondary-btn" href="#/catalog">VÀO KHO LƯU TRỮ ↗</a></div>
      : !current.items.length ? <div className="vault-invite-card"><div><h3>Bảng xếp hạng đang chờ phiên giao dịch mới</h3><p>Các ấn bản có lượt xem và xác nhận sở hữu cao nhất trong 7 ngày sẽ được vinh danh tại đây.</p></div><a className="secondary-btn" href="#/catalog">KHÁM PHÁ ẤN BẢN ↗</a></div>
      : <div className="panel trending-ranks">{current.items.map((item, i) => <div className="line-item" key={item.productId}><div><p className="eyebrow">RANK 0{i+1}</p><h3><a href={`#/product/${item.slug}`}>{item.name} ↗</a></h3><small>{item.confirmedUnits} ấn bản đã sở hữu · {item.views} lượt xem</small></div>{sort === 'TRENDING' && <strong>{item.score} điểm</strong>}</div>)}</div>}
  </section>
}

export function AdminAnalyticsPanel({ auth }: { auth: AuthResult }) {
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState('')
  const [refresh, setRefresh] = useState(0)
  const token = auth.accessToken
  useEffect(() => {
    const controller = new AbortController()
    void authenticatedFetch(`${base}/api/v1/admin/analytics`, { headers: { Authorization: `Bearer ${token}` }, signal: controller.signal })
      .then(response => { if (!response.ok) throw new Error(`HTTP ${response.status}`); return response.json() as Promise<Dashboard> })
      .then(result => { if (!controller.signal.aborted) { setData(result); setError('') } })
      .catch(() => { if (!controller.signal.aborted) setError('Không tải được Analytics. Hãy thử làm mới hoặc đăng nhập lại.') })
    return () => controller.abort()
  }, [token, refresh])
  return <div className="panel">
    <button className="secondary-btn" onClick={() => setRefresh(n => n+1)}>LÀM MỚI DỮ LIỆU</button>
    {error && <p role="alert">{error}</p>}
    {!data && !error && <p role="status">Đang tải…</p>}
    {data && <>
      <p className="subnote">{new Date(data.from).toLocaleString('vi-VN')} – {new Date(data.to).toLocaleString('vi-VN')} · Thu thập: {data.collectionEnabled ? 'BẬT' : 'TẮT'}</p>
      <div className="detail-stats"><div><span>LƯỢT XEM HỢP LỆ</span><b>{data.views}</b></div><div><span>SỐ BẢN ĐÃ XÁC NHẬN</span><b>{data.confirmedUnits}</b></div></div>
      <div className="detail-stats"><div><span>OUTBOX CHƯA ACK (TOÀN BỘ)</span><b>{data.pendingEvents}</b></div><div><span>MESSAGE LỖI (TOÀN BỘ)</span><b>{data.rejectedRecords}</b></div></div>
      <p className="subnote">Số liệu có độ trễ bất đồng bộ; outbox đã ACK không đồng nghĩa consumer đã xử lý xong. Không phải số tiền thực thu.</p>
      <h3>Top thịnh hành · điểm = lượt xem + 5 × số bản xác nhận</h3>
      {data.top.length === 0 ? <p>Chưa có dữ liệu.</p> : data.top.map((item,i) => <div className="line-item" key={item.productId}><div><h3>{i+1}. <a href={`#/product/${item.slug}`}>{item.name}</a></h3><small>{item.views} lượt xem · {item.confirmedUnits} bản</small></div><strong>{item.score}</strong></div>)}
    </>}
  </div>
}
