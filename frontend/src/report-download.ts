import { authenticatedFetch, type AuthResult } from './auth'

// PDF là dữ liệu nhị phân; protectedApi hiện tại chỉ hỗ trợ JSON.
export async function downloadReport(base: string, path: string, auth: AuthResult, filename: string) {
  const response = await authenticatedFetch(`${base}/api/v1/${path}`, {
    headers: { Authorization: `Bearer ${auth.accessToken}`, Accept: 'application/pdf' },
    cache: 'no-store',
  })
  if (!response.ok) throw new Error(`Không tải được PDF (HTTP ${response.status}). Kiểm tra quyền hoặc đăng nhập lại.`)
  if (!response.headers.get('Content-Type')?.includes('application/pdf')) throw new Error('Máy chủ không trả về PDF.')
  const url = URL.createObjectURL(await response.blob())
  const a = document.createElement('a')
  a.href = url; a.download = filename
  document.body.append(a)
  a.click(); a.remove()
  // Không giữ Blob URL vĩnh viễn; cho trình duyệt thời gian bắt đầu tải.
  window.setTimeout(() => URL.revokeObjectURL(url), 30000)
}
