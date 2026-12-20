@echo off
setlocal
cd /d "%~dp0" || exit /b 1
docker compose version || goto failed
docker info --format "{{.OSType}}" || goto failed
if exist ".env" goto check
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $rng=[Security.Cryptography.RandomNumberGenerator]::Create(); function New-LocalPassword { $b=New-Object byte[] 32; $rng.GetBytes($b); [BitConverter]::ToString($b).Replace('-','') }; $p=[IO.File]::Open((Join-Path (Get-Location) '.env'),'CreateNew','Write','None'); try { $w=[IO.StreamWriter]::new($p,[Text.Encoding]::ASCII); $w.WriteLine('MYSQL_PASSWORD='+(New-LocalPassword)); $w.WriteLine('MYSQL_ROOT_PASSWORD='+(New-LocalPassword)); $w.Flush() } finally { $p.Dispose(); $rng.Dispose() }" || goto failed
echo Created .env for local MySQL. Keep it private and retain it for restarts.
:check
findstr /x /c:"MYSQL_PASSWORD=change-me" /c:"MYSQL_ROOT_PASSWORD=change-root-password" ".env" >nul
if not errorlevel 1 (
  echo Replace the example passwords in .env before starting.
  goto failed
)
docker compose up -d --build --wait --wait-timeout 300 || goto failed
echo AICM is ready at http://127.0.0.1:8080/account
if defined AICM_NO_BROWSER exit /b 0
start "" http://127.0.0.1:8080/account
exit /b 0
:failed
echo Check Docker Desktop and the messages above.
if not defined AICM_NO_BROWSER pause
exit /b 1
