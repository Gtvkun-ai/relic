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

export function readSession(): AuthResult | null {
  try {
    const raw = sessionStorage.getItem(KEY)
    if (!raw) return null
    const saved = JSON.parse(raw) as StoredSession
    if (!saved.auth?.accessToken || Date.now() >= saved.expiresAt) {
      sessionStorage.removeItem(KEY)
      return null
    }
    return saved.auth
  } catch {
    return null
  }
}

export function saveSession(auth: AuthResult) {
  // Session storage instead of persistent localStorage; JWT expires in 15 minutes by default.
  try {
    sessionStorage.setItem(KEY, JSON.stringify({
      auth, expiresAt: Date.now() + auth.expiresInSeconds * 1000,
    } satisfies StoredSession))
  } catch { /* Storage blocked: session remains in component memory. */ }
}

export function clearSession() {
  try { sessionStorage.removeItem(KEY) } catch { /* private browsing */ }
}

export async function postAuth<T>(
  apiBaseUrl: string, path: string, payload: object, accessToken?: string,
): Promise<T> {
  const response = await fetch(`${apiBaseUrl}/api/v1/auth/${path}`, {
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
