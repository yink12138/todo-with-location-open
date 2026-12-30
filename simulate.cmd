@echo off
setlocal
set "SIM_PWSH="
for %%P in (pwsh.exe) do if not "%%~$PATH:P"=="" set "SIM_PWSH=%%~$PATH:P"
if not defined SIM_PWSH if exist "%ProgramFiles%\PowerShell\7\pwsh.exe" set "SIM_PWSH=%ProgramFiles%\PowerShell\7\pwsh.exe"
if not defined SIM_PWSH (
  echo PowerShell 7 was not found. Install it and run simulate.ps1.
  pause
  exit /b 1
)
"%SIM_PWSH%" -NoProfile -File "%~dp0simulate.ps1" %*
set "SIM_RESULT=%ERRORLEVEL%"
echo.
if "%SIM_RESULT%"=="0" (echo Simulation finished.) else (echo Simulation failed. Keep the error above for troubleshooting.)
if not "%SIM_NO_PAUSE%"=="1" pause
exit /b %SIM_RESULT%
