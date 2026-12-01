@echo off
title AgroStock Ganadero + Cloudflare Tunnel
echo ============================================================
echo      Iniciando AgroStock Ganadero (Java) + Cloudflare
echo ============================================================
echo.

set JAVA_HOME=C:\Program Files\Java\jdk-25
if "%JWT_SECRET%"=="" (
    for /f "delims=" %%i in ('powershell -NoProfile -Command "$b = New-Object byte[] 32; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)"') do set "JWT_SECRET=%%i"
)
if "%CORS_ALLOWED_ORIGINS%"=="" (
    set "CORS_ALLOWED_ORIGINS=http://localhost:*,http://127.0.0.1:*,https://*.trycloudflare.com"
)

echo [1/2] Iniciando servidor Java en el puerto 8000 (Modo Seguro Produccion: Auto-Auth DESACTIVADO)...
start /B "AgroStock-Java" "%JAVA_HOME%\bin\java.exe" -jar "target\agrostock-backend-1.0.0.jar" --server.port=8000 --security.auto-dev-auth=false

timeout /t 3 /nobreak >nul

echo [2/2] Creando Tunel Seguro HTTPS de Cloudflare...
echo.
echo ============================================================
echo  Tu aplicacion estara disponible en internet en la URL:
echo  (Copia el enlace 'https://xxxx.trycloudflare.com' que sale abajo)
echo ============================================================
echo.

".tools\cloudflared.exe" tunnel --url http://localhost:8000

pause
