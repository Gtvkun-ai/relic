import { useCallback, useEffect, useState } from 'react'
import { protectedApi } from './api-payment'
import type { AuthResult } from './auth'

export type DashboardSummary = {
  activeProducts: number
  archivedProducts: number
  ordersByStatus: {
    pending: number
    confirmed: number
    cancelled: number
    total: number
  }
  confirmedRevenue: {
    currency: string
    amount: number
    confirmedOrders: number
  }[]
  totalUsers: number
  activeUsers: number
  suspendedUsers: number
  openDrops: number
  pendingVnpayPayments: number
  recentPendingOrders: {
    orderId: string
    buyerEmail: string
    subtotal: number
    currency: string
    itemCount: number
    onlinePaymentStarted: boolean
    createdAt: string
  }[]
  lowStockProducts: {
    productId: string
    slug: string
    name: string
    onHand: number
    reserved: number
    available: number
    editionSize: number | null
    initialized: boolean
  }[]
}

const money = (n: number, currency = 'VND') =>
  new Intl.NumberFormat('vi-VN', { style: 'currency', currency, maximumFractionDigits: 0 }).format(n)

export function AdminDashboardPanel({
  base,
  auth,
  isAdmin,
}: {
  base: string
  auth: AuthResult
  isAdmin: boolean
}) {
  const [data, setData] = useState<DashboardSummary | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      const summary = await protectedApi<DashboardSummary>(base, 'admin/dashboard/summary', auth)
      setData(summary)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Không tải được dữ liệu tổng quan quản trị.')
    } finally {
      setLoading(false)
    }
  }, [base, auth])

  useEffect(() => {
    void load()
  }, [load])

  return (
    <div className="admin-dashboard">
      <div className="admin-toolbar">
        <span className="subnote">
          Số liệu tổng hợp trực tiếp từ cơ sở dữ liệu vận hành RELIC.
        </span>
        <button type="button" className="secondary-btn" disabled={loading} onClick={() => void load()}>
          {loading ? 'Đang tải…' : 'Làm mới ↻'}
        </button>
      </div>

      {error && <div role="alert" className="flash failure">{error}</div>}

      {!data && loading && <div className="panel"><p className="subnote">Đang tổng hợp chỉ số hệ thống…</p></div>}

      {data && (
        <>
          <div className="admin-kpi-grid">
            <article className="panel admin-kpi-card admin-kpi-accent">
              <span className="admin-kpi-label">DOANH THU ĐÃ XÁC NHẬN</span>
              {data.confirmedRevenue.length === 0 ? (
                <strong className="admin-kpi-value">{money(0, 'VND')}</strong>
              ) : (
                <div className="admin-kpi-stack">
                  {data.confirmedRevenue.map(row => (
                    <div key={row.currency} className="admin-kpi-currency-row">
                      <strong className="admin-kpi-value">{money(row.amount, row.currency)}</strong>
                      <small className="subnote">{row.confirmedOrders} đơn {row.currency}</small>
                    </div>
                  ))}
                </div>
              )}
              <a className="admin-kpi-link" href="#/admin/orders">Quản lý đơn hàng →</a>
            </article>

            <article className="panel admin-kpi-card">
              <span className="admin-kpi-label">ĐƠN HÀNG ({data.ordersByStatus.total})</span>
              <div className="admin-status-breakdown">
                <div><span className="admin-badge is-warning">CHỜ XỬ LÝ</span><b>{data.ordersByStatus.pending}</b></div>
                <div><span className="admin-badge is-success">ĐÃ XÁC NHẬN</span><b>{data.ordersByStatus.confirmed}</b></div>
                <div><span className="admin-badge is-muted">ĐÃ HỦY</span><b>{data.ordersByStatus.cancelled}</b></div>
              </div>
              <a className="admin-kpi-link" href="#/admin/orders">Xem danh sách đơn →</a>
            </article>

            <article className="panel admin-kpi-card">
              <span className="admin-kpi-label">SẢN PHẨM ACTIVE</span>
              <strong className="admin-kpi-value">{data.activeProducts}</strong>
              <small className="subnote">Đã lưu trữ: {data.archivedProducts} sản phẩm</small>
              <a className="admin-kpi-link" href="#/admin/products">Quản lý sản phẩm →</a>
            </article>

            <article className="panel admin-kpi-card">
              <span className="admin-kpi-label">NGƯỜI DÙNG</span>
              <strong className="admin-kpi-value">{data.totalUsers}</strong>
              <small className="subnote">Hoạt động: {data.activeUsers} · Tạm khoá: {data.suspendedUsers}</small>
              {isAdmin ? (
                <a className="admin-kpi-link" href="#/admin/users">Phân quyền & tài khoản →</a>
              ) : (
                <span className="subnote">Chỉ Admin quản lý tài khoản</span>
              )}
            </article>

            <article className="panel admin-kpi-card">
              <span className="admin-kpi-label">DROP ĐANG MỞ</span>
              <strong className="admin-kpi-value">{data.openDrops}</strong>
              <small className="subnote">Đợt phát hành giới hạn đang mở bán</small>
              <a className="admin-kpi-link" href="#/admin/drops">Quản lý Drops →</a>
            </article>

            <article className="panel admin-kpi-card">
              <span className="admin-kpi-label">VNPAY CHỜ ĐỐI SOÁT</span>
              <strong className={`admin-kpi-value${data.pendingVnpayPayments > 0 ? ' is-warn' : ''}`}>
                {data.pendingVnpayPayments}
              </strong>
              <small className="subnote">Giao dịch online chưa chốt kết quả</small>
              {isAdmin ? (
                <a className="admin-kpi-link" href="#/admin/payments">Mở đối soát VNPay →</a>
              ) : (
                <span className="subnote">Chỉ Admin đối soát VNPay</span>
              )}
            </article>
          </div>

          <div className="admin-grid admin-dashboard-lists">
            <div className="panel">
              <div className="admin-card-head">
                <div>
                  <p className="eyebrow">CẦN XỬ LÝ NGAY</p>
                  <h2>Đơn chờ xác nhận mới nhất</h2>
                </div>
                <a className="text-btn" href="#/admin/orders">Tất cả →</a>
              </div>
              {data.recentPendingOrders.length === 0 ? (
                <p className="subnote">Không có đơn hàng nào đang chờ xử lý.</p>
              ) : (
                <div className="data-table">
                  {data.recentPendingOrders.map(order => (
                    <div className="line-item" key={order.orderId}>
                      <div>
                        <b>#{order.orderId.slice(0, 8).toUpperCase()}</b>
                        <small>
                          {order.buyerEmail || 'Khách hàng'} · {order.itemCount} sản phẩm ·{' '}
                          {new Date(order.createdAt).toLocaleString('vi-VN')}
                        </small>
                      </div>
                      <div className="admin-row-end">
                        <span className={`admin-badge ${order.onlinePaymentStarted ? 'is-info' : 'is-warning'}`}>
                          {order.onlinePaymentStarted ? 'VNPAY' : 'CHỜ DUYỆT'}
                        </span>
                        <strong>{money(order.subtotal, order.currency)}</strong>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="panel">
              <div className="admin-card-head">
                <div>
                  <p className="eyebrow">CẢNH BÁO TỒN KHO</p>
                  <h2>Sản phẩm sắp hết / chưa mở kho</h2>
                </div>
                <a className="text-btn" href="#/admin/inventory">Nhập kho →</a>
              </div>
              {data.lowStockProducts.length === 0 ? (
                <p className="subnote">Tất cả sản phẩm đang bán đều có tồn kho ổn định (&gt; 5 bản khả dụng).</p>
              ) : (
                <div className="data-table">
                  {data.lowStockProducts.map(item => (
                    <div className="line-item" key={item.productId}>
                      <div>
                        <b>{item.name}</b>
                        <small>
                          {item.initialized
                            ? `Tồn thực: ${item.onHand} · Giữ chỗ: ${item.reserved} · Giới hạn: ${item.editionSize ?? '∞'}`
                            : `Chưa khởi tạo tồn kho · Giới hạn: ${item.editionSize ?? '—'}`}
                        </small>
                      </div>
                      <span
                        className={`admin-badge ${
                          !item.initialized ? 'is-muted' : item.available === 0 ? 'is-danger' : 'is-warning'
                        }`}
                      >
                        {!item.initialized ? 'CHƯA MỞ KHO' : item.available === 0 ? 'HẾT HÀNG' : `CÒN ${item.available}`}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  )
}
