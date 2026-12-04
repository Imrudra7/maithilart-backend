@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0maithilart.ps1" %*
exit /b %ERRORLEVEL%
