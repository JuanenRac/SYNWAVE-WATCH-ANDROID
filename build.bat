@echo off
REM SYNWAVE-WATCH-ANDROID - written by SYNWAVE-DOCS/tools/sync_ci_tools.py
cd /d "%~dp0"
call gradlew.bat -PsynwaveWear :wear:assembleDebug
if errorlevel 1 exit /b 1
