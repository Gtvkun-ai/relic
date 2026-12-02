# ============================================================
#  Seed đơn hàng demo cho khu admin RELIC (chạy qua API thật)
#  Tạo nhiều đơn ở các trạng thái: PENDING, CONFIRMED, CANCELLED
#  → trang Admin Orders / Reports / Analytics có dữ liệu để demo.
#  Chạy:  powershell -ExecutionPolicy Bypass -File seed-demo-orders.ps1
# ============================================================
$ErrorActionPreference = "Stop"
$base = "http://localhost:8080/api/v1"

$products = @(
  "0ce73ec0-4644-4449-a3ff-2d2f8bf97ead",  # Godzilla Minus One Poster
  "cea86406-0cc3-40b7-9184-7fb16725d475",  # Ultraman vs Jirahs
  "da17f625-e0b0-4fc1-a6df-a132d110794c",  # Street Fighter
  "560f00d4-8ae4-4e8d-8622-d4d64f6ec999",  # Adventure Time
  "d9a5d8bd-e35f-4672-9696-4a073ef4890c",  # Godzilla Hedorah
  "e071a9ae-3f45-400e-b687-332fcf67be03"   # Ultraman 1966
)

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
