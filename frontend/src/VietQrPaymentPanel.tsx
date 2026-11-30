import { useEffect, useMemo, useState } from 'react'
import { VietQR } from 'vietqr'
import { protectedApi } from './api-payment'
import type { AuthResult } from './auth'
import './vietqr-payment.css'

type VietQrConfig = {
  configured: boolean
  bankBin: string
  accountNumber: string
  accountName: string
}

type VietQrImageResponse = {
  data?: {
    code?: string
    desc?: string
    data?: { qrCode?: string; qrDataURL?: string | null }
  }
}

async function colorizeQr(dataUrl: string) {
  const image = new Image()
  image.src = dataUrl
  await image.decode()

  const canvas = document.createElement('canvas')
  canvas.width = image.naturalWidth
  canvas.height = image.naturalHeight
  const context = canvas.getContext('2d', { willReadFrequently: true })
  if (!context) throw new Error('Không thể tạo ảnh mã QR.')

  context.drawImage(image, 0, 0)
  const pixels = context.getImageData(0, 0, canvas.width, canvas.height)
  for (let i = 0; i < pixels.data.length; i += 4) {
    const dark = pixels.data[i] < 128
    pixels.data[i] = dark ? 169 : 255
    pixels.data[i + 1] = dark ? 79 : 254
    pixels.data[i + 2] = dark ? 39 : 250
    pixels.data[i + 3] = 255
  }
  context.putImageData(pixels, 0, 0)
  return canvas.toDataURL('image/png')
}

const money = new Intl.NumberFormat('vi-VN', {
  style: 'currency', currency: 'VND', maximumFractionDigits: 0,
})

export default function VietQrPaymentPanel({
  base, auth, orderId, amount, currency, canPay, isConfirmed, onConfirmed,
}: {
  base: string
  auth: AuthResult | null
  orderId: string
  amount: number | undefined
  currency: string | undefined
  canPay: boolean
  isConfirmed: boolean
  onConfirmed: () => Promise<void>
}) {
  const [config, setConfig] = useState<VietQrConfig | null>(null)
  const [configLoading, setConfigLoading] = useState(true)
  const [configError, setConfigError] = useState('')
  const [qrImage, setQrImage] = useState('')
  const [qrLoading, setQrLoading] = useState(false)
  const [qrError, setQrError] = useState('')
  const [copied, setCopied] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [confirmError, setConfirmError] = useState('')
  const memo = useMemo(
    () => `RELIC${orderId.replace(/[^a-z0-9]/gi, '').slice(-12).toUpperCase()}`,
    [orderId],
  )

  useEffect(() => {
    if (!auth) {
      setConfigLoading(false)
      setConfig(null)
      setConfigError('Đăng nhập để xem thông tin thanh toán.')
      return
    }
    let live = true
    setConfigLoading(true)
    setConfigError('')
    void protectedApi<VietQrConfig>(base, 'payments/vietqr/config', auth)
      .then(result => { if (live) setConfig(result) })
      .catch(() => { if (live) setConfigError('Không tải được cấu hình VietQR từ máy chủ.') })
      .finally(() => { if (live) setConfigLoading(false) })
    return () => { live = false }
  }, [base, auth])

  useEffect(() => {
    if (!config?.configured || !canPay || currency !== 'VND' || !amount || amount <= 0) {
      setQrImage('')
      setQrError('')
      setQrLoading(false)
      return
    }

    let live = true
    setQrLoading(true)
    setQrError('')
    const generator = new VietQR()
    void generator.genQRCodeBase64({
      bank: config.bankBin,
      accountName: config.accountName,
      accountNumber: config.accountNumber,
      amount: String(Math.round(amount)),
      memo,
      template: 'qr_only',
      media: 'png',
    }).then(async (response: VietQrImageResponse) => {
      const result = response.data
      const dataUrl = result?.data?.qrDataURL
      if (result?.code !== '00' || !dataUrl) {
        throw new Error(result?.desc || 'Không tạo được mã VietQR.')
      }
      const colored = await colorizeQr(dataUrl)
      if (live) setQrImage(colored)
    }).catch((error: unknown) => {
      if (live) setQrError(error instanceof Error ? error.message : 'Không tạo được mã VietQR.')
    }).finally(() => { if (live) setQrLoading(false) })
    return () => { live = false }
  }, [amount, canPay, config, currency, memo])

  const copy = async (value: string, key: string) => {
    try {
      await navigator.clipboard.writeText(value)
      setCopied(key)
      window.setTimeout(() => setCopied(current => current === key ? '' : current), 1600)
    } catch {
      setQrError('Trình duyệt không cho phép sao chép. Bạn có thể chọn và sao chép nội dung thủ công.')
    }
  }

  const confirmPaid = async () => {
    if (!auth) {
      setConfirmError('Đăng nhập để xác nhận đơn hàng.')
      return
    }
    if (!window.confirm('Chỉ tiếp tục nếu bạn đã chuyển khoản đúng số tiền và nội dung. Bản demo sẽ xác nhận đơn ngay, không tự kiểm tra giao dịch ngân hàng.')) return
    setConfirming(true)
    setConfirmError('')
    try {
      await protectedApi(base, `orders/${orderId}/confirm-vietqr`, auth, 'POST')
      await onConfirmed()
    } catch (error) {
      setConfirmError(error instanceof Error ? error.message : 'Không thể xác nhận thanh toán. Hãy thử lại.')
    } finally {
      setConfirming(false)
    }
  }

  return <section className="vietqr-card" aria-labelledby="vietqr-title">
    <header className="vietqr-header">
      <div className="vietqr-brand">
        <span className="vietqr-brand-mark" aria-hidden="true">◈</span>
        <span><strong>RELIC</strong><small>Thanh toán đơn hàng</small></span>
      </div>
      <span className="vietqr-badge">VIETQR · NAPAS 247</span>
    </header>

    <h2 id="vietqr-title" className="vietqr-title">Chuyển khoản bằng mã QR</h2>
    <p className="vietqr-lead">Quét bằng ứng dụng ngân hàng. Số tiền và nội dung chuyển khoản được điền sẵn.</p>

    {configLoading && <div className="vietqr-placeholder" role="status">Đang tải thông tin tài khoản nhận…</div>}
    {!configLoading && configError && <p className="vietqr-error" role="alert">{configError}</p>}
    {!configLoading && !configError && config && !config.configured && <p className="vietqr-error" role="alert">Tài khoản nhận VietQR chưa được cấu hình trên backend.</p>}
    {isConfirmed && <p className="vietqr-confirmed" role="status">Đơn hàng đã được xác nhận thanh toán trong bản demo RELIC.</p>}
    {config?.configured && currency === undefined && <div className="vietqr-placeholder" role="status">Đang tải tổng tiền đơn hàng…</div>}
    {config?.configured && currency !== undefined && currency !== 'VND' && <p className="vietqr-error" role="alert">VietQR chỉ hỗ trợ đơn hàng thanh toán bằng VND.</p>}
    {config?.configured && !canPay && !isConfirmed && currency === 'VND' && <p className="vietqr-error" role="status">Đơn hàng không còn ở trạng thái chờ thanh toán.</p>}
    {qrLoading && <div className="vietqr-placeholder" role="status">Đang tạo mã VietQR…</div>}
    {qrError && <p className="vietqr-error" role="alert">{qrError}</p>}
    {confirmError && <p className="vietqr-error" role="alert">{confirmError}</p>}

    {qrImage && config && <>
      <div className="vietqr-image-frame">
        <img src={qrImage} alt={`VietQR ${money.format(amount ?? 0)} với nội dung ${memo}`} />
        <div className="vietqr-center-logo" aria-label="Logo RELIC">
          <span aria-hidden="true">◈</span><small>RELIC</small>
        </div>
      </div>

      <p className="vietqr-scan-hint">Quét mã bằng ứng dụng ngân hàng hỗ trợ VietQR. Thông tin người nhận và nội dung đã có sẵn trong mã.</p>
      <div className="vietqr-amount">
        <span>Số tiền đơn hàng</span><strong>{money.format(amount ?? 0)}</strong>
      </div>
      <dl className="vietqr-details">
        <div><dt>Người nhận</dt><dd>{config.accountName}</dd></div>
        <div>
          <dt>Số tài khoản</dt>
          <dd><span>{config.accountNumber}</span><button type="button" onClick={() => void copy(config.accountNumber, 'account')}>{copied === 'account' ? 'ĐÃ SAO CHÉP' : 'SAO CHÉP'}</button></dd>
        </div>
        <div>
          <dt>Nội dung chuyển khoản</dt>
          <dd><span>{memo}</span><button type="button" onClick={() => void copy(memo, 'memo')}>{copied === 'memo' ? 'ĐÃ SAO CHÉP' : 'SAO CHÉP'}</button></dd>
        </div>
        <div><dt>Ngân hàng</dt><dd>{config.bankBin === '970422' ? 'MB Bank' : `Mã ngân hàng ${config.bankBin}`}</dd></div>
      </dl>
      <p className="vietqr-notice">Chuyển khoản là giao dịch thật. Nút xác nhận bên dưới chỉ phục vụ bản demo đồ án và không tự đối soát biến động ngân hàng. Chỉ bấm sau khi đã chuyển đúng số tiền và nội dung.</p>
      <button type="button" className="vietqr-confirm-button" disabled={confirming || !canPay} onClick={() => void confirmPaid()}>
        {confirming ? 'ĐANG XÁC NHẬN…' : 'XÁC NHẬN ĐÃ THANH TOÁN'}
      </button>
    </>}
  </section>
}
