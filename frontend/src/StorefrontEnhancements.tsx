import { useEffect, useState, type FormEvent } from 'react'
import { resolveMediaUrl, type CatalogProduct } from './api-catalog'
import { authenticatedFetch, type AuthResult } from './auth'

type PromotionOffer = {
  id: string
  eyebrow?: string
  title: string
  description: string
  code?: string
  expiresAt?: string
  href?: string
}

type SupportProduct = Pick<CatalogProduct,
  'id' | 'slug' | 'name' | 'price' | 'currency' | 'limitedEdition' | 'editionSize' | 'primaryImageUrl' | 'images'
>

type RecommendationResult = {
  mode: 'AI' | 'FILTER' | 'NO_MATCH' | 'NEED_CONTEXT'
  products: SupportProduct[]
}

const promotions = readPromotions()

const support = {
  email: import.meta.env.VITE_RELIC_SUPPORT_EMAIL?.trim() ?? '',
  phone: import.meta.env.VITE_RELIC_SUPPORT_PHONE?.trim() ?? '',
  hours: import.meta.env.VITE_RELIC_SUPPORT_HOURS?.trim() ?? '',
  zalo: safeHttpsUrl(import.meta.env.VITE_RELIC_SUPPORT_ZALO_URL?.trim() || 'https://zaloapp.com/qr/p/prrcfb5w20x7'),
  telegram: safeHttpsUrl(import.meta.env.VITE_RELIC_SUPPORT_TELEGRAM_URL?.trim() ?? ''),
}

function readPromotions(): PromotionOffer[] {
  try {
    const parsed = JSON.parse(import.meta.env.VITE_RELIC_PROMOTIONS_JSON ?? '[]') as unknown
    if (!Array.isArray(parsed)) return []
    return parsed.flatMap((item, index) => {
      if (!item || typeof item !== 'object') return []
      const value = item as Record<string, unknown>
      if (typeof value.title !== 'string' || typeof value.description !== 'string') return []
      if (typeof value.expiresAt === 'string' && Date.parse(value.expiresAt) < Date.now()) return []
      return [{
        id: typeof value.id === 'string' ? value.id : `offer-${index}`,
        eyebrow: typeof value.eyebrow === 'string' ? value.eyebrow : undefined,
        title: value.title,
        description: value.description,
        code: typeof value.code === 'string' ? value.code.trim() : undefined,
        expiresAt: typeof value.expiresAt === 'string' ? value.expiresAt : undefined,
        href: typeof value.href === 'string' ? value.href : undefined,
      }]
    })
  } catch {
    return []
  }
}

function safeHttpsUrl(value: string): string {
  try {
    const url = new URL(value)
    return url.protocol === 'https:' ? url.toString() : ''
  } catch {
    return ''
  }
}

export function PromotionSection() {
  const [copied, setCopied] = useState('')
  const [copyError, setCopyError] = useState('')

  async function copyCode(code: string) {
    setCopyError('')
    try {
      await navigator.clipboard.writeText(code)
      setCopied(code)
      window.setTimeout(() => setCopied(current => current === code ? '' : current), 1800)
    } catch {
      setCopyError('Không sao chép được mã. Bạn có thể chọn và sao chép thủ công.')
    }
  }

  return <section className="section promotions-section" aria-labelledby="promotions-heading">
    <div className="section-title">
      <div><p className="eyebrow">RELIC / MEMBER OFFERS</p><h2 id="promotions-heading">Ưu đãi dành cho nhà sưu tầm.</h2></div>
      <a href="#/drops">XEM ĐỢT PHÁT HÀNH →</a>
    </div>
    {promotions.length === 0 ? (
      <div className="promotion-empty">
        <span className="promotion-mark" aria-hidden="true">✳</span>
        <div><h3>Chưa có voucher đang áp dụng.</h3><p>Ưu đãi sẽ xuất hiện tại đây khi RELIC mở chương trình mới.</p></div>
        <a href="#/drops">Theo dõi lịch phát hành ↗</a>
      </div>
    ) : (
      <div className="promotion-grid">
        {promotions.map(offer => <article className="promotion-card" key={offer.id}>
          <p className="eyebrow">{offer.eyebrow || 'RELIC / OFFER'}</p>
          <h3>{offer.title}</h3>
          <p>{offer.description}</p>
          {offer.expiresAt && <small>Đến {new Date(offer.expiresAt).toLocaleDateString('vi-VN')}</small>}
          <div className="promotion-card-actions">
            {offer.code && <>
              <code>{offer.code}</code>
              <button type="button" className="secondary-btn" onClick={() => void copyCode(offer.code!)}>{copied === offer.code ? 'ĐÃ SAO CHÉP ✓' : 'SAO CHÉP MÃ'}</button>
            </>}
            {offer.href?.startsWith('#/') && <a href={offer.href}>XEM CHI TIẾT ↗</a>}
          </div>
        </article>)}
      </div>
    )}
    {copyError && <p className="promotion-copy-error" role="status">{copyError}</p>}
  </section>
}

export function SupportContacts({ onOpenChat }: { onOpenChat: () => void }) {
  const phoneHref = support.phone ? `tel:${support.phone.replace(/[^\d+]/g, '')}` : ''
  const emailHref = support.email ? `mailto:${support.email}` : ''

  return <section className="footer-support" aria-labelledby="footer-support-heading">
    <div className="footer-support-heading">
      <p className="eyebrow">COLLECTOR CARE</p>
      <h2 id="footer-support-heading">Cần hỗ trợ?</h2>
      {support.hours && <p>Giờ hỗ trợ: {support.hours}</p>}
    </div>
    <div className="footer-support-links">
      <button type="button" onClick={onOpenChat}>Chat với RELIC ↗</button>
      {phoneHref && <a href={phoneHref}>Gọi {support.phone}</a>}
      {emailHref && <a href={emailHref}>Email RELIC</a>}
      {support.zalo && <a href="/zalo-support.html" target="_blank" rel="noreferrer">Zalo ↗</a>}
      {support.telegram && <a href={support.telegram} target="_blank" rel="noreferrer">Telegram ↗</a>}
    </div>
  </section>
}

export function SupportWidget({ apiBaseUrl, auth }: { apiBaseUrl: string; auth: AuthResult | null }) {
  const [open, setOpen] = useState(false)
  const [preference, setPreference] = useState('')
  const [budget, setBudget] = useState('')
  const [limitedOnly, setLimitedOnly] = useState(true)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<RecommendationResult | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const openChat = () => setOpen(true)
    window.addEventListener('relic-support-open', openChat)
    return () => window.removeEventListener('relic-support-open', openChat)
  }, [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!auth || busy || !preference.trim()) return
    setBusy(true); setError(''); setResult(null)
    try {
      const response = await authenticatedFetch(`${apiBaseUrl}/api/v1/assistant/recommend`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.accessToken}` },
        body: JSON.stringify({ preference: preference.trim(), maxBudget: budget ? Number(budget) : null, limitedOnly }),
        signal: AbortSignal.timeout(16000),
      })
      if (!response.ok) throw new Error(`HTTP ${response.status}`)
      setResult(await response.json() as RecommendationResult)
    } catch {
      setError('Chưa tải được gợi ý. Bạn vẫn có thể tìm sản phẩm trong Kho lưu trữ.')
    } finally {
      setBusy(false)
    }
  }

  return <div className="support-widget">
    {open && <section className="support-chat-panel" role="dialog" aria-label="Cố vấn sưu tầm RELIC">
      <header className="support-chat-header">
        <div><span className="support-status-dot" aria-hidden="true"/><div><strong>Cố vấn sưu tầm RELIC</strong><small>Gợi ý ấn bản theo sở thích & ngân sách</small></div></div>
        <button type="button" aria-label="Đóng Cố vấn sưu tầm" onClick={() => setOpen(false)}>×</button>
      </header>
      <div className="support-concierge-body">
        {!auth ? <div className="support-login-invite">
          <h3>Đặc quyền Thành viên RELIC</h3>
          <p>Đăng nhập để Cố vấn sưu tầm gợi ý các ấn bản giới hạn hợp với phong cách và ngân sách của bạn.</p>
          <a className="primary-btn" href="#/login">ĐĂNG NHẬP MỞ KHÓA <span aria-hidden="true">↗</span></a>
        </div> : <form className="support-concierge-form" onSubmit={submit}>
          <label htmlFor="support-preference">Bạn thích vật phẩm phong cách nào?</label>
          <textarea id="support-preference" rows={3} maxLength={500} required value={preference} onChange={event => setPreference(event.target.value)} placeholder="Ví dụ: Vật phẩm mặt trăng, tối giản, để bàn làm việc" />
          <label htmlFor="support-budget">Ngân sách tối đa (VND, không bắt buộc)</label>
          <input id="support-budget" type="number" min="1" max="1000000000000" step="1" value={budget} onChange={event => setBudget(event.target.value)} placeholder="2000000" />
          <label><input type="checkbox" checked={limitedOnly} onChange={event => setLimitedOnly(event.target.checked)} /> Chỉ phiên bản giới hạn</label>
          <button className="primary-btn" disabled={busy || !preference.trim()}>{busy ? 'ĐANG TÌM…' : 'GỢI Ý SẢN PHẨM'}</button>
          {error && <p role="alert">{error}</p>}
          {result && <div aria-live="polite">
            <p>{result.mode === 'AI' ? 'Gợi ý theo sở thích bằng Spring AI.' : result.mode === 'FILTER' ? 'Đang dùng bộ lọc Kho lưu trữ (AI chưa khả dụng). Xếp hạng theo mức khớp tên, mô tả và bộ sưu tập.' : result.mode === 'NEED_CONTEXT' ? 'Hãy thêm chủ đề hoặc nhân vật bạn yêu thích để nhận gợi ý phù hợp.' : 'Không có sản phẩm khớp với chủ đề này.'}</p>
            {result.mode === 'AI' && result.products.length === 0 && <p>AI không tìm được ứng viên phù hợp. Hãy thử thay đổi sở thích.</p>}
            {result.products.length > 0 && <div className="support-product-results">
              {result.products.map(product => {
                const image = resolveMediaUrl(apiBaseUrl, product.primaryImageUrl) ?? resolveMediaUrl(apiBaseUrl, product.images?.[0]?.imageUrl)
                return <a className="support-product-card" href={`#/product/${product.slug}`} key={product.id}>
                  <span className="support-product-thumb">{image ? <img src={image} alt="" loading="lazy"/> : <span aria-hidden="true">✧</span>}</span>
                  <span className="support-product-copy"><strong>{product.name}</strong><small>{product.limitedEdition ? `Bản giới hạn${product.editionSize ? ` · ${product.editionSize} bản` : ''}` : 'Ấn bản RELIC'} · {new Intl.NumberFormat('vi-VN', { style: 'currency', currency: product.currency }).format(product.price)}</small></span>
                  <b aria-hidden="true">↗</b>
                </a>
              })}
            </div>}
            {result.products.length > 0 && <p className="support-chat-note">Giá tại thời điểm truy vấn. Kiểm tra tồn kho và giá cuối trước khi đặt.</p>}
          </div>}
        </form>}
      </div>
      <nav className="support-quick-links" aria-label="Lối tắt RELIC">
        <a href="#/catalog">Kho lưu trữ</a>
        <a href="#/drops">Lịch phát hành</a>
        <a href="#/account">Chứng nhận & đơn hàng</a>
      </nav>
      <div className="support-contact-menu">
        <a className="support-contact-toggle" href="/zalo-support.html" target="_blank" rel="noreferrer" aria-label="Mở đường dẫn quét mã Zalo RELIC">
          <span>Liên hệ hỗ trợ</span><span aria-hidden="true">↗</span>
        </a>
      </div>
      <p className="support-chat-note">Gợi ý do Cố vấn AI tạo khi bạn đăng nhập. Không nhập mật khẩu hoặc thông tin thanh toán.</p>
    </section>}
    <button type="button" className="support-launcher" aria-label={open ? 'Đóng Cố vấn sưu tầm' : 'Mở Cố vấn sưu tầm RELIC'} aria-expanded={open} onClick={() => setOpen(value => !value)}>
      <span aria-hidden="true">{open ? '×' : '✳'}</span><span>{open ? 'Đóng' : 'Cố vấn'}</span>
    </button>
  </div>
}
