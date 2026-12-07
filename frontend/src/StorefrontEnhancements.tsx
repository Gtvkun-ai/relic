import { useEffect, useRef, useState, type FormEvent } from 'react'
import { fetchCatalog, resolveMediaUrl, type CatalogProduct } from './api-catalog'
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

type SupportMessage = {
  id: number
  role: 'assistant' | 'visitor'
  text: string
  href?: string
  linkText?: string
  products?: SupportProduct[]
  followUpContext?: string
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

function normalizeQuestion(value: string) {
  return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/đ/g, 'd')
}

function extractCatalogQuery(question: string) {
  let query = question.trim().replace(/\s+/g, ' ')
  const prefixes = [
    /^(?:cho\s+(?:mình|tôi)|giúp\s+(?:mình|tôi))\s+/iu,
    /^(?:(?:mình|tôi|bạn)\s+(?:muốn|cần|đang\s+tìm|tìm|có))\s+/iu,
    /^(?:tìm(?:\s+kiếm)?|kiếm|xem|mua|search(?:\s+for)?|find(?:\s+me)?|show(?:\s+me)?)\s+/iu,
    /^(?:sản phẩm|vật phẩm|ấn bản)\s+/iu,
  ]
  for (let pass = 0; pass < 4; pass++) {
    const previous = query
    for (const prefix of prefixes) query = query.replace(prefix, '')
    if (query === previous) break
  }
  query = query
    .replace(/\s+(?:giá(?:\s+bao\s+nhiêu)?|bao\s+nhiêu(?:\s+tiền)?|còn\s+không|có\s+không|không|nhé|nha|ạ|please)\s*[?.!,]*$/iu, '')
    .replace(/^[\s?.!,;:]+|[\s?.!,;:]+$/g, '')
    .trim()
  if (/^(?:sản phẩm|vật phẩm|ấn bản|kho lưu trữ|catalog|shop)$/iu.test(query)) return ''
  return query.slice(0, 100)
}

function budgetFromQuestion(question: string): number | null {
  const value = normalizeQuestion(question)
  const match = value.match(/(?:ngan sach|budget|duoi|toi da|khoang|tam)\s*(?:la|:)?\s*([\d.,]+)\s*(ty|trieu|tr|m|k|nghin|ngan)?/i)
    ?? value.match(/([\d.,]+)\s*(ty|trieu|tr|m|k|nghin|ngan)\b/i)
  if (!match) return null
  const raw = match[1]
  const number = /^\d{1,3}(?:[.,]\d{3})+$/.test(raw)
    ? Number(raw.replace(/[.,]/g, ''))
    : Number(raw.replace(',', '.'))
  const unit = match[2] ?? ''
  const multiplier = unit === 'ty' ? 1_000_000_000
    : ['trieu', 'tr', 'm'].includes(unit) ? 1_000_000
      : ['k', 'nghin', 'ngan'].includes(unit) ? 1_000
        : 1
  const amount = Math.round(number * multiplier)
  return Number.isSafeInteger(amount) && amount > 0 && amount <= 1_000_000_000_000 ? amount : null
}

async function answerFor(question: string, apiBaseUrl: string, auth: AuthResult | null): Promise<Omit<SupportMessage, 'id' | 'role'>> {
  const value = normalizeQuestion(question)
  if (/^(xin chao|chao|hello|hi|hey|relic oi|ban oi|cam on|thanks)$/.test(value)) {
    return { text: 'Chào bạn! Gửi tên tác phẩm để mình tìm trong Kho lưu trữ, hoặc hỏi về đơn hàng, lịch phát hành và chứng nhận nhé.' }
  }
  if (/drop|phat hanh|mo ban|lich/.test(value)) {
    return { text: 'Bạn có thể xem lịch mở bán, quy mô phát hành và trạng thái từng đợt tại mục Đợt phát hành.', href: '#/drops', linkText: 'Mở lịch phát hành' }
  }
  if (/thanh toan|gio hang|cart|dat hang|don hang/.test(value)) {
    return { text: 'Mở giỏ để xem các ấn bản đã chọn. Đơn hàng và trạng thái thanh toán nằm trong tài khoản của bạn.', href: '#/cart', linkText: 'Mở giỏ sưu tầm' }
  }
  if (/chung nhan|xac thuc|serial|coa/.test(value)) {
    return { text: 'Hồ sơ mỗi ấn bản công khai thông tin edition và serial. Chứng nhận của đơn đã mua có trong mục Chứng nhận sau khi đăng nhập.', href: '#/account', linkText: 'Mở tài khoản RELIC' }
  }
  if (/tai khoan|dang nhap|ho so/.test(value)) {
    return { text: 'Đăng nhập để xem hồ sơ, đơn hàng, thông báo và chứng nhận sưu tầm của bạn.', href: '#/account', linkText: 'Mở tài khoản' }
  }
  if (/giao hang|van chuyen|ship|doi tra|hoan tien|bao hanh|gio ho tro/.test(value)) {
    return { text: 'Mình chưa có dữ liệu chính sách giao hàng hoặc đổi trả để xác nhận. Bạn có thể dùng các kênh liên hệ trực tiếp ở cuối cửa sổ chat để hỏi RELIC.' }
  }

  const wantsRecommendation = /goi y|tu van|nen mua|nen chon|phu hop|ngan sach|qua tang|recommend|suggest|budget|gift/.test(value)
  if (wantsRecommendation) {
    if (!auth) {
      return { text: 'Để gợi ý theo sở thích và ngân sách bằng Cố vấn AI, bạn cần đăng nhập. Nếu đã biết tên tác phẩm, gửi tên đó để mình tìm công khai trong kho.', href: '#/login', linkText: 'Đăng nhập mở Cố vấn AI' }
    }
    try {
      const response = await authenticatedFetch(`${apiBaseUrl}/api/v1/assistant/recommend`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.accessToken}` },
        body: JSON.stringify({ preference: question.trim(), maxBudget: budgetFromQuestion(question), limitedOnly: /limited|gioi han|doc ban/.test(value) }),
        signal: AbortSignal.timeout(16000),
      })
      if (!response.ok) throw new Error(`AI request failed with ${response.status}`)
      const result = await response.json() as RecommendationResult
      if (result.mode === 'NEED_CONTEXT') {
        return {
          text: 'Mình cần biết thêm gu của người nhận để tránh đoán mò. Bạn ấy thích phim/hoạt hình, game hay nhân vật nào? Ngân sách khoảng bao nhiêu? Ví dụ: “hoạt hình, poster, dưới 2 triệu”.',
          followUpContext: question.trim(),
        }
      }
      if (result.mode === 'NO_MATCH' || result.products.length === 0) {
        return { text: 'Mình chưa tìm được ấn bản phù hợp với mô tả và ngân sách này. Thử nới ngân sách hoặc mô tả gu sưu tầm khác nhé.' }
      }
      return {
        text: result.mode === 'AI'
          ? 'Cố vấn AI đã chọn các ấn bản khớp nhất với sở thích của bạn:'
          : 'AI chưa khả dụng lúc này; mình đã xếp hạng sản phẩm theo chủ đề, mô tả và bộ sưu tập:',
        products: result.products.slice(0, 3),
      }
    } catch {
      return { text: 'Mình chưa gọi được Cố vấn AI lúc này. Bạn vẫn có thể tìm sản phẩm theo tên trong Kho lưu trữ.', href: '#/catalog', linkText: 'Mở Kho lưu trữ' }
    }
  }

  const query = extractCatalogQuery(question)
  if (!query) {
    return { text: 'Bạn có thể gửi tên tác phẩm, nghệ sĩ hoặc chủ đề để mình tìm sản phẩm. Mình cũng hỗ trợ lịch phát hành, giỏ hàng và chứng nhận.', href: '#/catalog', linkText: 'Mở Kho lưu trữ' }
  }

  try {
    const result = await fetchCatalog(apiBaseUrl, { page: 0, q: query })
    if (result.items.length === 0) {
      return { text: `Mình chưa tìm thấy sản phẩm khớp với “${query}”. Thử từ khóa ngắn hơn hoặc mở bộ lọc trong Kho lưu trữ nhé.`, href: `#/catalog?q=${encodeURIComponent(query)}`, linkText: 'Mở kết quả tìm kiếm' }
    }
    return {
      text: `Mình tìm thấy ${result.totalItems} kết quả cho “${query}”. Đây là vài ấn bản phù hợp nhất:`,
      products: result.items.slice(0, 3),
    }
  } catch {
    return { text: 'Kho lưu trữ chưa phản hồi được. Bạn có thể thử lại trực tiếp ở trang tìm kiếm.', href: `#/catalog?q=${encodeURIComponent(query)}`, linkText: 'Thử tìm trong kho' }
  }
}

const quickQuestions = [
  { label: 'Tìm ấn bản', question: 'Tìm sản phẩm', href: '#/catalog' },
  { label: 'Gợi ý bằng AI', question: 'Gợi ý ấn bản phù hợp', href: '#/login' },
  { label: 'Lịch phát hành', question: 'Lịch phát hành', href: '#/drops' },
  { label: 'Chứng nhận', question: 'Chứng nhận và serial', href: '#/account' },
]

export function SupportWidget({ apiBaseUrl, auth }: { apiBaseUrl: string; auth: AuthResult | null }) {
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState('')
  const [busy, setBusy] = useState(false)
  const nextMessageId = useRef(1)
  const messagesRef = useRef<HTMLDivElement | null>(null)
  const pendingRecommendationContext = useRef<string | null>(null)
  const [messages, setMessages] = useState<SupportMessage[]>([
    { id: 0, role: 'assistant', text: 'Chào bạn! Gửi tên tác phẩm để mình tìm trong kho, hoặc hỏi về đơn hàng, lịch phát hành và chứng nhận nhé.' },
  ])

  useEffect(() => {
    const openChat = () => setOpen(true)
    window.addEventListener('relic-support-open', openChat)
    return () => window.removeEventListener('relic-support-open', openChat)
  }, [])

  useEffect(() => {
    const pane = messagesRef.current
    if (pane) pane.scrollTo({ top: pane.scrollHeight, behavior: 'smooth' })
  }, [messages, busy, open])

  async function sendMessage(question: string) {
    const value = question.trim()
    if (!value || busy) return
    const valueNormalized = normalizeQuestion(value)
    const isSupportQuestion = /drop|phat hanh|mo ban|lich|thanh toan|gio hang|cart|dat hang|don hang|chung nhan|xac thuc|serial|coa|tai khoan|dang nhap|ho so|giao hang|van chuyen|ship|doi tra|hoan tien|bao hanh/.test(valueNormalized)
    const followUp = isSupportQuestion ? null : pendingRecommendationContext.current
    pendingRecommendationContext.current = null
    const questionWithContext = followUp ? `${followUp}\nThông tin bổ sung: ${value}` : value
    const visitorId = nextMessageId.current++
    const assistantId = nextMessageId.current++
    setMessages(current => [...current,
      { id: visitorId, role: 'visitor', text: value },
    ])
    setDraft('')
    setBusy(true)
    try {
      const answer = await answerFor(questionWithContext, apiBaseUrl, auth)
      if (answer.followUpContext) pendingRecommendationContext.current = answer.followUpContext
      setMessages(current => [...current, { id: assistantId, role: 'assistant', ...answer }])
    } catch {
      setMessages(current => [...current, { id: assistantId, role: 'assistant', text: 'Mình gặp lỗi khi xử lý câu hỏi. Bạn thử lại hoặc tìm trực tiếp trong Kho lưu trữ nhé.', href: '#/catalog', linkText: 'Mở Kho lưu trữ' }])
    } finally {
      setBusy(false)
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    sendMessage(draft)
  }

  return <div className="support-widget">
    {open && <section className="support-chat-panel" role="dialog" aria-label="Chat hỗ trợ RELIC">
      <header className="support-chat-header">
        <div><span className="support-status-dot" aria-hidden="true"/><div><strong>Trợ lý RELIC</strong><small>Tìm trong kho · gợi ý sưu tầm · hỗ trợ nhanh</small></div></div>
        <button type="button" aria-label="Đóng chat hỗ trợ" onClick={() => setOpen(false)}>×</button>
      </header>
      <div className="support-chat-messages" aria-live="polite" aria-busy={busy} ref={messagesRef}>
        {messages.map(message => <div className={`support-message is-${message.role}`} key={message.id}>
          <p>{message.text}</p>
          {message.href && <a href={message.href}>{message.linkText} ↗</a>}
          {message.products && <div className="support-product-results">
            {message.products.map(product => {
              const image = resolveMediaUrl(apiBaseUrl, product.primaryImageUrl) ?? resolveMediaUrl(apiBaseUrl, product.images?.[0]?.imageUrl)
              return <a className="support-product-card" href={`#/product/${product.slug}`} key={product.id}>
                <span className="support-product-thumb">{image ? <img src={image} alt="" loading="lazy"/> : <span aria-hidden="true">✧</span>}</span>
                <span className="support-product-copy"><strong>{product.name}</strong><small>{product.limitedEdition ? `Bản giới hạn${product.editionSize ? ` · ${product.editionSize} bản` : ''}` : 'Ấn bản RELIC'} · {new Intl.NumberFormat('vi-VN', { style: 'currency', currency: product.currency }).format(product.price)}</small></span>
                <b aria-hidden="true">↗</b>
              </a>
            })}
          </div>}
        </div>)}
        {busy && <div className="support-message support-typing" role="status">Đang tìm trong kho…</div>}
      </div>
      <div className="support-quick-questions" aria-label="Câu hỏi nhanh">
        {quickQuestions.map(item => <button type="button" key={item.href} disabled={busy} onClick={() => void sendMessage(item.question)}>{item.label}</button>)}
      </div>
      <div className="support-contact-menu">
        <a className="support-contact-toggle" href="/zalo-support.html" target="_blank" rel="noreferrer" aria-label="Mở đường dẫn quét mã Zalo RELIC">
          <span>Liên hệ hỗ trợ</span><span aria-hidden="true">↗</span>
        </a>
      </div>
      <form className="support-chat-form" onSubmit={submit}>
        <label className="visually-hidden" htmlFor="support-chat-input">Nhập câu hỏi</label>
        <input id="support-chat-input" value={draft} onChange={event => setDraft(event.target.value)} maxLength={240} disabled={busy} placeholder="Ví dụ: tìm Godzilla, gợi ý quà 2 triệu…" />
        <button type="submit" disabled={busy || !draft.trim()}>{busy ? 'Đang tìm…' : 'Gửi'}</button>
      </form>
      <p className="support-chat-note">Tìm kiếm dùng dữ liệu RELIC; gợi ý AI yêu cầu đăng nhập. Không nhập mật khẩu hoặc thông tin thanh toán.</p>
    </section>}
    <button type="button" className="support-launcher" aria-label={open ? 'Đóng chat hỗ trợ' : 'Mở chat hỗ trợ RELIC'} aria-expanded={open} onClick={() => setOpen(value => !value)}>
      <span aria-hidden="true">{open ? '×' : '✳'}</span><span>{open ? 'Đóng' : 'Hỗ trợ'}</span>
    </button>
  </div>
}
