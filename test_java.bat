@echo off
echo ============================================================
echo      Ejecutando Suite de Tests de AgroStock Ganadero
echo ============================================================
echo.
set JAVA_HOME=C:\Program Files\Java\jdk-25
".tools\apache-maven-3.9.9\bin\mvn.cmd" test
echo.
if %ERRORLEVEL% equ 0 (
    echo [EXITO] Todos los tests unitarios y de integracion pasaron correctamente.
) else (
    echo [ERROR] Se detectaron fallos en los tests. Revisa el reporte arriba.
)
pause
