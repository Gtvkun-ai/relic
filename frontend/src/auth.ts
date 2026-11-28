export type AccountView = {
  id: string
  email: string
  status: string
  roles: string[]
}

export type AuthResult = {
  tokenType: string
  accessToken: string
  expiresInSeconds: number
  account: AccountView
}

type StoredSession = { auth: AuthResult; expiresAt: number }
const KEY = 'relic-auth-v1'
let memorySession: StoredSession | null = null
export const SESSION_EXPIRED = 'relic-session-expired'
export function sessionExpiresAt(auth: AuthResult): number {
  return memorySession?.auth.accessToken === auth.accessToken ? memorySession.expiresAt : 0
}
// Bỏ qua 401 từ request cũ sau khi người dùng đã đăng nhập tài khoản mới.
export async function authenticatedFetch(input: string, init: RequestInit): Promise<Response> {
  const token = new Headers(init.headers).get('Authorization')
  if (token && token === `Bearer ${memorySession?.auth.accessToken}` && memorySession && Date.now() >= memorySession.expiresAt) {
    window.dispatchEvent(new CustomEvent(SESSION_EXPIRED, { detail: memorySession.auth.accessToken }))
    throw new Error('Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.')
  }
  const response = await fetch(input, init)
  if (response.status === 401 && memorySession && token === `Bearer ${memorySession.auth.accessToken}`) {
    window.dispatchEvent(new CustomEvent(SESSION_EXPIRED, { detail: memorySession.auth.accessToken }))
  }
  return response
}

export function readSession(): AuthResult | null {
  try {
    const raw = sessionStorage.getItem(KEY)
    if (!raw) { memorySession = null; return null }
    const saved = JSON.parse(raw) as StoredSession
    if (!saved.auth?.accessToken || !Number.isFinite(saved.expiresAt) || Date.now() >= saved.expiresAt) {
      memorySession = null; sessionStorage.removeItem(KEY)
      return null
    }
    memorySession = saved
    return saved.auth
  } catch {
    memorySession = null; return null
  }
}

export function saveSession(auth: AuthResult) {
  memorySession = { auth, expiresAt: Date.now() + auth.expiresInSeconds * 1000 }
  // Session storage instead of persistent localStorage; JWT expires in 15 minutes by default.
  try {
    sessionStorage.setItem(KEY, JSON.stringify(memorySession))
  } catch { /* Storage blocked: session remains in component memory. */ }
}

export function clearSession() {
  memorySession = null
  try { sessionStorage.removeItem(KEY) } catch { /* private browsing */ }
}

export async function postAuth<T>(
  apiBaseUrl: string, path: string, payload: object, accessToken?: string,
): Promise<T> {
  const response = await authenticatedFetch(`${apiBaseUrl}/api/v1/auth/${path}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
    },
    body: JSON.stringify(payload),
  })
  if (!response.ok) {
    let message = `HTTP ${response.status}`
    try {
      const error = await response.json() as { message?: string; detail?: string }
      message = error.message || error.detail || message
    } catch { /* invalid JSON error response */ }
    throw new Error(message)
  }
  return await response.json() as T
}
