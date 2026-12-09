<#
    run-all.ps1 - chay ca bo sectest theo thu tu (LOCAL ONLY).

    Chi tro vao RELIC tren MAY CUA BAN: http://localhost:8080
    KHONG tro vao VPS / VNPay that / host khong so huu.
    Cac script Python da tu tu choi target khong phai localhost (_guard.py);
    file .ps1 nay KHONG tim cach bypass dieu do.

    Dung:  .\run-all.ps1            (bo qua pip install)
           .\run-all.ps1 -Deps      (chay pip install -r requirements.txt truoc)
#>
param(
    [switch]$Deps
)

$ErrorActionPreference = "Stop"

# Lam viec ngay trong thu muc sectest (khong di ra ngoai).
Set-Location -LiteralPath $PSScriptRoot

Write-Host "===================================================================="
Write-Host "  RELIC LOCAL-ONLY SECURITY TEST KIT  (run-all.ps1)"
Write-Host "  Target: http://localhost:8080  (chi localhost)"
Write-Host "  Chung minh TINH DUNG DUOI TAN CONG, khong phai nang luc chiu tai."
Write-Host "===================================================================="
Write-Host ""

# --- Kiem tra Python ---
$python = Get-Command python -ErrorAction SilentlyContinue
if (-not $python) {
    Write-Host "[x] Khong tim thay 'python' trong PATH. Cai Python 3.11+ roi chay lai."
    return
}

# --- Cai dependencies (tuy chon: -Deps) ---
if ($Deps) {
    Write-Host "[i] Cai dependencies..."
    python -m pip install -r requirements.txt
    Write-Host ""
} else {
    Write-Host "[i] Bo qua pip install. Chay '.\run-all.ps1 -Deps' neu can cai:"
    Write-Host "    python -m pip install -r requirements.txt"
    Write-Host ""
}

# --- Bootstrap: tao token/productId/orderId ---
Write-Host "[i] Chay bootstrap.py de lay token/productId/orderId..."
python bootstrap.py
if ($LASTEXITCODE -ne 0) {
    Write-Host "[x] bootstrap.py that bai. Kiem tra RELIC da chay tren localhost:8080 chua."
    return
}
Write-Host ""

if (-not (Test-Path -LiteralPath ".env.local.bat")) {
    Write-Host "[x] Khong thay .env.local.bat. bootstrap.py chua sinh duoc bien moi truong."
    return
}

# Nap bien tu .env.local.bat (dang 'set KEY=VALUE') vao $env: cho tien trinh nay.
foreach ($line in Get-Content -LiteralPath ".env.local.bat") {
    if ($line -match '^\s*set\s+([^=]+)=(.*)$') {
        $name = $matches[1].Trim()
        $value = $matches[2]
        Set-Item -Path ("Env:" + $name) -Value $value
    }
}
Write-Host "[i] Da nap bien tu .env.local.bat."
Write-Host ""

# --- SECTEST_STOCK: catalog khong lo ton kho that -> placeholder ---
if ([string]::IsNullOrEmpty($env:SECTEST_STOCK)) {
    $env:SECTEST_STOCK = "3"
    Write-Host "[!] SECTEST_STOCK chua dat. Dung tam placeholder = 3."
    Write-Host "    Hay dat dung ton kho con lai (kiem tra qua admin inventory) truoc khi"
    Write-Host "    dien giai ket qua race_oversell:  `$env:SECTEST_STOCK = '<so that>'"
    Write-Host ""
}

function Pause-Step {
    Write-Host ""
    Read-Host "Nhan Enter de tiep tuc"
}

# =====================  CHAY 7 SCRIPT THEO THU TU  =====================

Write-Host "=== [1/7] recon.py (trinh sat, khong can token) ==="
python recon.py
Pause-Step

Write-Host "=== [2/7] graphql_probe.py (phan quyen GraphQL admin) ==="
if ([string]::IsNullOrEmpty($env:SECTEST_TOKEN1)) {
    Write-Host "[!] Khong co SECTEST_TOKEN1 - chay graphql_probe.py khong co customer-token."
    python graphql_probe.py
} else {
    python graphql_probe.py --customer-token $env:SECTEST_TOKEN1
}
Pause-Step

Write-Host "=== [3/7] auth_attack.py (tan cong xac thuc JWT) ==="
if ([string]::IsNullOrEmpty($env:SECTEST_TOKEN1)) {
    Write-Host "[!] Khong co SECTEST_TOKEN1 - chay auth_attack.py khong co customer-token."
    python auth_attack.py
} else {
    python auth_attack.py --customer-token $env:SECTEST_TOKEN1
}
Pause-Step

Write-Host "=== [4/7] ai_inject.py (grounding AI / prompt injection) ==="
if ([string]::IsNullOrEmpty($env:SECTEST_TOKEN1)) {
    Write-Host "[!] Bo qua ai_inject.py: can SECTEST_TOKEN1 (--customer-token bat buoc)."
} else {
    python ai_inject.py --customer-token $env:SECTEST_TOKEN1
}
Pause-Step

Write-Host "=== [5/7] race_oversell.py (oversell dua checkout) ==="
if ([string]::IsNullOrEmpty($env:SECTEST_PRODUCT_ID)) {
    Write-Host "[!] Bo qua race_oversell.py: thieu SECTEST_PRODUCT_ID."
} elseif ([string]::IsNullOrEmpty($env:SECTEST_TOKEN2)) {
    Write-Host "[!] Bo qua race_oversell.py: can >= 2 token CUSTOMER de tao dua."
} else {
    $raceArgs = @("--product-id", $env:SECTEST_PRODUCT_ID, "--stock", $env:SECTEST_STOCK,
                  "--token", $env:SECTEST_TOKEN1, "--token", $env:SECTEST_TOKEN2)
    if (-not [string]::IsNullOrEmpty($env:SECTEST_TOKEN3)) { $raceArgs += @("--token", $env:SECTEST_TOKEN3) }
    if (-not [string]::IsNullOrEmpty($env:SECTEST_TOKEN4)) { $raceArgs += @("--token", $env:SECTEST_TOKEN4) }
    python race_oversell.py @raceArgs
}
Pause-Step

Write-Host "=== [6/7] payment_forge.py (IPN gia) ==="
if ([string]::IsNullOrEmpty($env:SECTEST_ORDER_ID)) {
    Write-Host "[!] Bo qua payment_forge.py: thieu SECTEST_ORDER_ID."
    Write-Host "    Chay lai bootstrap.py khi co san pham con hang, hoac dat tay:"
    Write-Host "      `$env:SECTEST_ORDER_ID = '<orderId PENDING>'"
    Write-Host "      `$env:SECTEST_AMOUNT = '<so tien VND>'"
} elseif ([string]::IsNullOrEmpty($env:SECTEST_AMOUNT)) {
    Write-Host "[!] Bo qua payment_forge.py: thieu SECTEST_AMOUNT (so tien VND cua don)."
} else {
    python payment_forge.py --order-id $env:SECTEST_ORDER_ID --amount-vnd $env:SECTEST_AMOUNT
}
Pause-Step

Write-Host "=== [7/7] failopen_abuse.py (fail-open khi AI qua tai) ==="
if ([string]::IsNullOrEmpty($env:SECTEST_TOKEN1)) {
    Write-Host "[!] Bo qua failopen_abuse.py: can SECTEST_TOKEN1 (--customer-token bat buoc)."
} elseif ([string]::IsNullOrEmpty($env:SECTEST_PRODUCT_ID)) {
    Write-Host "[i] Chay failopen_abuse.py khong co --product-id (bo qua buoc checkout that)."
    python failopen_abuse.py --customer-token $env:SECTEST_TOKEN1
} else {
    python failopen_abuse.py --customer-token $env:SECTEST_TOKEN1 --product-id $env:SECTEST_PRODUCT_ID
}
Write-Host ""

Write-Host "===================================================================="
Write-Host "  XONG. Ket qua hien ngay tren tung man hinh o moi buoc [+]/[!]."
Write-Host "  Marker [+] = phong thu giu vung; [!] = can xem lai."
Write-Host "  Ghi chu: day CHUNG MINH TINH DUNG DUOI TAN CONG tren localhost,"
Write-Host "  KHONG phai benchmark nang luc chiu tai (throughput/p99/HA)."
Write-Host "===================================================================="
