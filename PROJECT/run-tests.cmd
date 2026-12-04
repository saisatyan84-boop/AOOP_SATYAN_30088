@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"

where mvn >nul 2>&1
if %ERRORLEVEL%==0 (
    call mvn test
    exit /b %ERRORLEVEL%
)

for /d %%D in ("%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.12-bin\*") do (
    if exist "%%D\apache-maven-3.9.12\bin\mvn.cmd" (
        call "%%D\apache-maven-3.9.12\bin\mvn.cmd" test
        exit /b !ERRORLEVEL!
    )
)

echo [ERROR] Maven was not found on PATH or in %USERPROFILE%\.m2\wrapper\dists.
exit /b 1
