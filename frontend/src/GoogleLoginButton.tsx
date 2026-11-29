import { useEffect, useRef, useState } from 'react'

type CredentialResponse = { credential: string }
type GoogleIdentity = {
  accounts: {
    id: {
      initialize: (options: {
        client_id: string
        callback: (response: CredentialResponse) => void
        ux_mode: 'popup'
        auto_select: false
      }) => void
      renderButton: (element: HTMLElement, options: {
        type: 'standard'
        theme: 'outline'
        size: 'large'
        text: 'signin_with' | 'continue_with'
        width: number
      }) => void
    }
  }
}

declare global { interface Window { google?: GoogleIdentity } }

let scriptLoading: Promise<void> | null = null
let initializedClientId: string | null = null
let currentCredentialHandler: ((credential: string) => void) | null = null

function loadGoogleScript() {
  if (window.google) return Promise.resolve()
  if (!scriptLoading) {
    scriptLoading = new Promise<void>((resolve, reject) => {
      const script = document.createElement('script')
      script.src = 'https://accounts.google.com/gsi/client'
      script.async = true
      script.defer = true
      script.onload = () => resolve()
      script.onerror = () => reject(new Error('Could not load Google Sign-In'))
      document.head.appendChild(script)
    }).catch((reason: unknown) => {
      scriptLoading = null
      throw reason
    })
  }
  return scriptLoading
}

export default function GoogleLoginButton({
  clientId, isLinking, onCredential,
}: {
  clientId: string
  isLinking: boolean
  onCredential: (credential: string) => void
}) {
  const containerRef = useRef<HTMLDivElement>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    currentCredentialHandler = onCredential
    return () => {
      if (currentCredentialHandler === onCredential) currentCredentialHandler = null
    }
  }, [onCredential])

  useEffect(() => {
    if (!clientId || !window.isSecureContext) return
    let live = true
    loadGoogleScript().then(() => {
      if (!live || !window.google || !containerRef.current) return
      // GIS initialization is page-wide; keep its callback pointed at the current React screen.
      if (initializedClientId !== clientId) {
        window.google.accounts.id.initialize({
          client_id: clientId,
          ux_mode: 'popup',
          auto_select: false,
          callback: ({ credential }) => {
            if (credential) currentCredentialHandler?.(credential)
          },
        })
        initializedClientId = clientId
      }
      containerRef.current.replaceChildren()
      window.google.accounts.id.renderButton(containerRef.current, {
        type: 'standard', theme: 'outline', size: 'large',
        text: isLinking ? 'continue_with' : 'signin_with', width: 260,
      })
    }).catch(() => { if (live) setError('Không tải được nút Google. Kiểm tra mạng.') })
    return () => { live = false }
  }, [clientId, isLinking])

  if (!clientId) {
    return <p className="auth-hint">Chưa cấu hình Google Client ID hoặc đang tải cấu hình. Xem docs/google-login.md.</p>
  }
  if (!window.isSecureContext) return <p role="alert">Google Sign-In cần HTTPS hoặc localhost.</p>
  return <div>
    <div ref={containerRef} className="google-signin-button" aria-label="Google Sign-In" />
    {error && <p className="auth-error" role="alert">{error}</p>}
  </div>
}
