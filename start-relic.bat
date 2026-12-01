@echo off
REM ============================================================
REM  RELIC - Bật toàn bộ hệ thống online (Docker + Tunnel)
REM  Double-click file này là xong, không cần gõ lệnh.
REM ============================================================

echo [1/2] Bat Docker (12 container)...
cd /d "%~dp0infra"
docker compose -f docker-compose.yml -f docker-compose.microservices.yml --profile app --profile mail --profile distributed --profile ai up -d

echo.
echo [2/2] Bat named tunnel (backend online tai https://api.relic-vn.de5.net)...
echo Giu cua so nay mo trong luc demo. Dong cua so = tat backend online.
echo.
echo Frontend: https://relic-vn.pages.dev
echo Backend:  https://api.relic-vn.de5.net
echo.
cloudflared tunnel run relic-backend
