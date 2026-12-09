@echo off
REM ====================================================================
REM  run-all.bat - chay ca bo sectest theo thu tu (LOCAL ONLY).
REM  Chi tro vao RELIC tren MAY CUA BAN: http://localhost:8080
REM  KHONG tro vao VPS / VNPay that / host khong so huu.
REM  Cac script Python da tu tu choi target khong phai localhost (_guard.py);
REM  file .bat nay KHONG tim cach bypass dieu do.
REM ====================================================================
setlocal

REM Lam viec ngay trong thu muc sectest (khong di ra ngoai).
cd /d "%~dp0"

echo ====================================================================
echo   RELIC LOCAL-ONLY SECURITY TEST KIT  (run-all.bat)
echo   Target: http://localhost:8080  (chi localhost)
echo   Chung minh TINH DUNG DUOI TAN CONG, khong phai nang luc chiu tai.
echo ====================================================================
echo.

REM --- Kiem tra Python ---
where python >nul 2>nul
if errorlevel 1 (
    echo [x] Khong tim thay 'python' trong PATH. Cai Python 3.11+ roi chay lai.
    goto :end
)

REM --- Cai dependencies (tuy chon: dung /deps de bat) ---
if /i "%~1"=="/deps" (
    echo [i] Cai dependencies...
    python -m pip install -r requirements.txt
    echo.
) else (
    echo [i] Bo qua pip install. Chay "run-all.bat /deps" neu can cai:
    echo     python -m pip install -r requirements.txt
    echo.
)

REM --- Bootstrap: tao token/productId/orderId roi nap vao env ---
echo [i] Chay bootstrap.py de lay token/productId/orderId...
python bootstrap.py
if errorlevel 1 (
    echo [x] bootstrap.py that bai. Kiem tra RELIC da chay tren localhost:8080 chua.
    goto :end
)
echo.

if not exist ".env.local.bat" (
    echo [x] Khong thay .env.local.bat. bootstrap.py chua sinh duoc bien moi truong.
    goto :end
)
call ".env.local.bat"
echo [i] Da nap bien tu .env.local.bat.
echo.

REM --- SECTEST_STOCK: catalog khong lo ton kho that -> dat placeholder ---
if "%SECTEST_STOCK%"=="" (
    set "SECTEST_STOCK=3"
    echo [!] SECTEST_STOCK chua dat. Dung tam placeholder = 3.
    echo     Hay dat dung ton kho con lai (kiem tra qua admin inventory) truoc khi
    echo     dien giai ket qua race_oversell:  set SECTEST_STOCK=^<so that^>
    echo.
)

REM =====================  CHAY 7 SCRIPT THEO THU TU  =====================

echo === [1/7] recon.py (trinh sat, khong can token) ===
python recon.py
echo.
pause

echo === [2/7] graphql_probe.py (phan quyen GraphQL admin) ===
if "%SECTEST_TOKEN1%"=="" (
    echo [!] Khong co SECTEST_TOKEN1 - chay graphql_probe.py khong co customer-token.
    python graphql_probe.py
) else (
    python graphql_probe.py --customer-token %SECTEST_TOKEN1%
)
echo.
pause

echo === [3/7] auth_attack.py (tan cong xac thuc JWT) ===
if "%SECTEST_TOKEN1%"=="" (
    echo [!] Khong co SECTEST_TOKEN1 - chay auth_attack.py khong co customer-token.
    python auth_attack.py
) else (
    python auth_attack.py --customer-token %SECTEST_TOKEN1%
)
echo.
pause

echo === [4/7] ai_inject.py (grounding AI / prompt injection) ===
if "%SECTEST_TOKEN1%"=="" (
    echo [!] Bo qua ai_inject.py: can SECTEST_TOKEN1 (--customer-token bat buoc).
) else (
    python ai_inject.py --customer-token %SECTEST_TOKEN1%
)
echo.
pause

echo === [5/7] race_oversell.py (oversell dua checkout) ===
if "%SECTEST_PRODUCT_ID%"=="" (
    echo [!] Bo qua race_oversell.py: thieu SECTEST_PRODUCT_ID.
) else if "%SECTEST_TOKEN2%"=="" (
    echo [!] Bo qua race_oversell.py: can >= 2 token CUSTOMER de tao dua.
) else (
    call :run_race
)
echo.
pause

echo === [6/7] payment_forge.py (IPN gia) ===
if "%SECTEST_ORDER_ID%"=="" (
    echo [!] Bo qua payment_forge.py: thieu SECTEST_ORDER_ID.
    echo     Chay lai bootstrap.py khi co san pham con hang, hoac dat tay:
    echo       set SECTEST_ORDER_ID=^<orderId PENDING^>
    echo       set SECTEST_AMOUNT=^<so tien VND^>
) else if "%SECTEST_AMOUNT%"=="" (
    echo [!] Bo qua payment_forge.py: thieu SECTEST_AMOUNT (so tien VND cua don).
) else (
    python payment_forge.py --order-id %SECTEST_ORDER_ID% --amount-vnd %SECTEST_AMOUNT%
)
echo.
pause

echo === [7/7] failopen_abuse.py (fail-open khi AI qua tai) ===
if "%SECTEST_TOKEN1%"=="" (
    echo [!] Bo qua failopen_abuse.py: can SECTEST_TOKEN1 (--customer-token bat buoc).
) else if "%SECTEST_PRODUCT_ID%"=="" (
    echo [i] Chay failopen_abuse.py khong co --product-id (bo qua buoc checkout that).
    python failopen_abuse.py --customer-token %SECTEST_TOKEN1%
) else (
    python failopen_abuse.py --customer-token %SECTEST_TOKEN1% --product-id %SECTEST_PRODUCT_ID%
)
echo.

echo ====================================================================
echo   XONG. Ket qua hien ngay tren tung man hinh o moi buoc [+]/[!].
echo   Marker [+] = phong thu giu vung; [!] = can xem lai.
echo   Ghi chu: day CHUNG MINH TINH DUNG DUOI TAN CONG tren localhost,
echo   KHONG phai benchmark nang luc chiu tai (throughput/p99/HA).
echo ====================================================================
goto :end

REM --- Subroutine: dung lenh race_oversell voi 2-4 token (tranh delayed expansion) ---
:run_race
set "RACE_TOKENS=--token %SECTEST_TOKEN1% --token %SECTEST_TOKEN2%"
if not "%SECTEST_TOKEN3%"=="" set "RACE_TOKENS=%RACE_TOKENS% --token %SECTEST_TOKEN3%"
if not "%SECTEST_TOKEN4%"=="" set "RACE_TOKENS=%RACE_TOKENS% --token %SECTEST_TOKEN4%"
python race_oversell.py --product-id %SECTEST_PRODUCT_ID% --stock %SECTEST_STOCK% %RACE_TOKENS%
goto :eof

:end
endlocal
pause
