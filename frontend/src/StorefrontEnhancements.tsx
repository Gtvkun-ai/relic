import { useEffect, useRef, useState, type FormEvent } from 'react'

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
}

const promotions = readPromotions()

const support = {
  email: import.meta.env.VITE_RELIC_SUPPORT_EMAIL?.trim() ?? '',
  phone: import.meta.env.VITE_RELIC_SUPPORT_PHONE?.trim() ?? '',
  hours: import.meta.env.VITE_RELIC_SUPPORT_HOURS?.trim() ?? '',
  zalo: safeHttpsUrl(import.meta.env.VITE_RELIC_SUPPORT_ZALO_URL?.trim() ?? ''),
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
      {support.zalo && <a href={support.zalo} target="_blank" rel="noreferrer">Zalo ↗</a>}
      {support.telegram && <a href={support.telegram} target="_blank" rel="noreferrer">Telegram ↗</a>}
    </div>
  </section>
}

function normalizeQuestion(value: string) {
  return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd').toLowerCase()
}

function answerFor(question: string): Omit<SupportMessage, 'id' | 'role'> {
  const value = normalizeQuestion(question)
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
  if (/tim|san pham|vat pham|kho|catalog|bo suu tap/.test(value)) {
    return { text: 'Bạn có thể tìm theo tên tác phẩm, nghệ sĩ hoặc chủ đề, rồi lọc theo bộ sưu tập trong Kho lưu trữ.', href: '#/catalog', linkText: 'Mở Kho lưu trữ' }
  }
  return { text: 'Mình có thể giúp bạn tìm ấn bản, xem lịch phát hành, kiểm tra chứng nhận hoặc mở giỏ hàng. Chọn một mục nhanh bên dưới nhé.' }
}

const quickQuestions = [
  { label: 'Tìm ấn bản', question: 'Tìm sản phẩm', href: '#/catalog' },
  { label: 'Lịch phát hành', question: 'Lịch phát hành', href: '#/drops' },
  { label: 'Chứng nhận', question: 'Chứng nhận và serial', href: '#/account' },
]

export function SupportWidget() {
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState('')
  const nextMessageId = useRef(1)
  const phoneHref = support.phone ? `tel:${support.phone.replace(/[^\d+]/g, '')}` : ''
  const [messages, setMessages] = useState<SupportMessage[]>([
    { id: 0, role: 'assistant', text: 'Xin chào. Bạn cần hỗ trợ tìm ấn bản, lịch phát hành hay đơn hàng?' },
  ])

  useEffect(() => {
    const openChat = () => setOpen(true)
    window.addEventListener('relic-support-open', openChat)
    return () => window.removeEventListener('relic-support-open', openChat)
  }, [])

  function sendMessage(question: string) {
    const value = question.trim()
    if (!value) return
    const answer = answerFor(value)
    const visitorId = nextMessageId.current++
    const assistantId = nextMessageId.current++
    setMessages(current => [...current,
      { id: visitorId, role: 'visitor', text: value },
      { id: assistantId, role: 'assistant', ...answer },
    ])
    setDraft('')
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    sendMessage(draft)
  }

  return <div className="support-widget">
    {open && <section className="support-chat-panel" role="dialog" aria-label="Chat hỗ trợ RELIC">
      <header className="support-chat-header">
        <div><span className="support-status-dot" aria-hidden="true"/><div><strong>Trợ lý RELIC</strong><small>Hỗ trợ nhanh cho nhà sưu tầm</small></div></div>
        <button type="button" aria-label="Đóng chat hỗ trợ" onClick={() => setOpen(false)}>×</button>
      </header>
      <div className="support-chat-messages" aria-live="polite">
        {messages.map(message => <div className={`support-message is-${message.role}`} key={message.id}>
          <p>{message.text}</p>
          {message.href && <a href={message.href}>{message.linkText} ↗</a>}
        </div>)}
      </div>
      <div className="support-quick-questions" aria-label="Câu hỏi nhanh">
        {quickQuestions.map(item => <button type="button" key={item.href} onClick={() => sendMessage(item.question)}>{item.label}</button>)}
      </div>
      <form className="support-chat-form" onSubmit={submit}>
        <label className="visually-hidden" htmlFor="support-chat-input">Nhập câu hỏi</label>
        <input id="support-chat-input" value={draft} onChange={event => setDraft(event.target.value)} maxLength={240} placeholder="Bạn cần hỗ trợ điều gì?" />
        <button type="submit" disabled={!draft.trim()}>Gửi</button>
      </form>
      {(phoneHref || support.email || support.zalo || support.telegram) && <div className="support-chat-contact-links" aria-label="Kênh liên hệ trực tiếp">
        {phoneHref && <a href={phoneHref}>Gọi RELIC</a>}
        {support.email && <a href={`mailto:${support.email}`}>Email</a>}
        {support.zalo && <a href={support.zalo} target="_blank" rel="noreferrer">Zalo ↗</a>}
        {support.telegram && <a href={support.telegram} target="_blank" rel="noreferrer">Telegram ↗</a>}
      </div>}
      <p className="support-chat-note">Trợ lý cung cấp hướng dẫn nhanh. Không nhập mật khẩu hoặc thông tin thanh toán.</p>
    </section>}
    <button type="button" className="support-launcher" aria-label={open ? 'Đóng chat hỗ trợ' : 'Mở chat hỗ trợ RELIC'} aria-expanded={open} onClick={() => setOpen(value => !value)}>
      <span aria-hidden="true">{open ? '×' : '✳'}</span><span>{open ? 'Đóng' : 'Hỗ trợ'}</span>
    </button>
  </div>
}
