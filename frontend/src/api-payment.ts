import { authenticatedFetch, type AuthResult } from './auth'

export type CartView = {
  cartId: string | null
  totalQuantity: number
  items: { productId: string; name: string; quantity: number; currency: string; lineTotal: number }[]
  totals: { currency: string; amount: number }[]
}
export type OrderView = { orderId: string; status: string; currency: string; subtotal: number }
export type PaymentStatus = { orderId: string; txnRef: string; status: string; amountVnd: number; responseCode: string | null }
export type PaymentStart = { orderId: string; txnRef: string; status: string; paymentUrl: string }

export async function protectedApi<T>(base: string, path: string, auth: AuthResult, method: string = 'GET', body?: object): Promise<T> {
  const response = await authenticatedFetch(`${base}/api/v1/${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${auth.accessToken}`,
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  })
  if (!response.ok) {
    let message = `HTTP ${response.status}`
    try { const error = await response.json() as { message?: string; code?: string }; message = [error.code, error.message].filter(Boolean).join(': ') || message }
    catch { /* non-JSON error */ }
    throw new Error(message)
  }
  if (response.status === 204) {
    return undefined as T
  }
  return response.json() as Promise<T>
}

export async function protectedUpload<T>(base: string, path: string, auth: AuthResult, formData: FormData): Promise<T> {
  const response = await authenticatedFetch(`${base}/api/v1/${path}`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${auth.accessToken}`,
    },
    body: formData,
  })
  if (!response.ok) {
    let message = `HTTP ${response.status}`
    try { const error = await response.json() as { message?: string; code?: string }; message = [error.code, error.message].filter(Boolean).join(': ') || message }
    catch { /* non-JSON error */ }
    throw new Error(message)
  }
  return response.json() as Promise<T>
}
