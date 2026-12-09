@echo off
chcp 65001 >nul
cd /d "%~dp0"
where python >nul 2>nul
if errorlevel 1 (
    echo [LOI] Khong tim thay Python trong PATH. Cai Python 3.11+ roi chay lai.
    pause
    exit /b 1
)
python demo_runner.py %*
