@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0deploy\start-local.ps1"
if errorlevel 1 pause
