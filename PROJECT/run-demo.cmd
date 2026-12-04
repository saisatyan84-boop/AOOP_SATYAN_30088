@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"
chcp 65001 >nul

set "MVN_CMD="
where mvn >nul 2>&1
if %ERRORLEVEL%==0 set "MVN_CMD=mvn"

if not defined MVN_CMD (
    for /d %%D in ("%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.12-bin\*") do (
        if exist "%%D\apache-maven-3.9.12\bin\mvn.cmd" (
            set "MVN_CMD=%%D\apache-maven-3.9.12\bin\mvn.cmd"
        )
    )
)

if defined MVN_CMD (
    call "%MVN_CMD%" -q compile
    if errorlevel 1 exit /b 1
) else (
    if not exist "target\classes" mkdir "target\classes"
    dir /s /b src\main\java\*.java > target\sources.txt
    javac -encoding UTF-8 -d target\classes @target\sources.txt
    if errorlevel 1 exit /b 1
)

java -Dfile.encoding=UTF-8 -ea -cp target\classes com.klu.attendance.bootstrap.AttendanceSystemDemo
