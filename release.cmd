@echo off
setlocal
rem Double-click to make a release. The work is in tools/release.sh.
cd /d "%~dp0"
set "GIT_BASH=%ProgramFiles%\Git\bin\bash.exe"
if not exist "%GIT_BASH%" set "GIT_BASH=%LocalAppData%\Programs\Git\bin\bash.exe"
if exist "%GIT_BASH%" (
  "%GIT_BASH%" tools/release.sh
) else (
  echo Git for Windows is needed: https://git-scm.com/download/win
)
echo.
pause
