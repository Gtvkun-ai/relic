# ============================================================
#  Seed đơn hàng demo cho khu admin RELIC (chạy qua API thật)
#  Tạo nhiều đơn ở các trạng thái: PENDING, CONFIRMED, CANCELLED
#  → trang Admin Orders / Reports / Analytics có dữ liệu để demo.
#  Chạy:  powershell -ExecutionPolicy Bypass -File seed-demo-orders.ps1
# ============================================================
$ErrorActionPreference = "Stop"
$base = "http://localhost:8080/api/v1"

# Catalog seed (LocalCatalogDemoData) tạo product theo SLUG với UUID.randomUUID(),
# nên không thể hardcode id. Resolve id động theo slug từ API public GET /products.
$neededSlugs = @(
  "godzilla-minus-one-poster",            # Godzilla Minus One Poster
  "ultraman-vs-jirahs-poster",            # Ultraman vs Jirahs
  "street-fighter-poster",                # Street Fighter
  "adventure-time-poster-timed-edition",  # Adventure Time
  "godzilla-hedorah-soft-vinyl-set",      # Godzilla Hedorah
  "ultraman-soft-vinyl-1966"              # Ultraman 1966
)

$catalog = Invoke-RestMethod -Uri "$base/products?size=100&page=0" -Method Get -TimeoutSec 15
$slugToId = @{}
foreach ($item in $catalog.items) { $slugToId[$item.slug] = $item.id }

$products = foreach ($slug in $neededSlugs) {
  if (-not $slugToId.ContainsKey($slug)) {
    throw "Seed khong tim thay slug '$slug' — hay seed catalog truoc (profile local)."
  }
  $slugToId[$slug]
}

# Admin token (để confirm/cancel)
$admin = Invoke-RestMethod -Uri "$base/auth/login" -Method Post -ContentType "application/json" `
  -Body (@{ email="admin@relic.local"; password="admin-secret-2026" } | ConvertTo-Json) -TimeoutSec 15
$ah = @{ Authorization = "Bearer $($admin.accessToken)" }

function New-Order($productId, $qty) {
  $email = "demo$(Get-Random)@relic.local"
  $reg = Invoke-RestMethod -Uri "$base/auth/register" -Method Post -ContentType "application/json" `
    -Body (@{ email=$email; password="password-123" } | ConvertTo-Json) -TimeoutSec 15
  $h = @{ Authorization = "Bearer $($reg.accessToken)" }
  Invoke-RestMethod -Uri "$base/cart/items" -Method Post -ContentType "application/json" -Headers $h `
    -Body (@{ productId=$productId; quantity=$qty } | ConvertTo-Json) -TimeoutSec 15 | Out-Null
  $order = Invoke-RestMethod -Uri "$base/orders/checkout" -Method Post -ContentType "application/json" -Headers $h -TimeoutSec 15
  return $order.orderId
}

$confirmed = 0; $cancelled = 0; $pending = 0
# 6 đơn CONFIRMED (kích email + analytics)
for ($i = 0; $i -lt 6; $i++) {
  $oid = New-Order $products[$i % $products.Count] (($i % 2) + 1)
  Invoke-RestMethod -Uri "$base/orders/$oid/confirm" -Method Post -ContentType "application/json" -Headers $ah -TimeoutSec 15 | Out-Null
  $confirmed++
  Start-Sleep -Milliseconds 300
}
# 3 đơn CANCELLED
for ($i = 0; $i -lt 3; $i++) {
  $oid = New-Order $products[$i % $products.Count] 1
  Invoke-RestMethod -Uri "$base/orders/$oid/cancel" -Method Post -ContentType "application/json" -Headers $ah -TimeoutSec 15 | Out-Null
  $cancelled++
  Start-Sleep -Milliseconds 300
}
# 4 đơn PENDING (để nguyên chờ xử lý)
for ($i = 0; $i -lt 4; $i++) {
  New-Order $products[$i % $products.Count] 1 | Out-Null
  $pending++
  Start-Sleep -Milliseconds 300
}

Write-Output "=== SEED XONG ==="
Write-Output "CONFIRMED: $confirmed | CANCELLED: $cancelled | PENDING: $pending"
Write-Output "Mo khu admin -> Don hang / Bao cao de xem."
