@echo off
setlocal
cd /d "%~dp0.."
py -3.12 Desktop\prepare_desktop.py --check >nul 2>&1
if errorlevel 1 py -3.12 Desktop\prepare_desktop.py
if errorlevel 1 (
  echo Source preparation failed. Read Desktop\README.md
  exit /b 1
)
py -3.12 Desktop\dedsec_desktop.py %*
