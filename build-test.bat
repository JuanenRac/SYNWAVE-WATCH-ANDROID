@echo off
REM SYNWAVE-WATCH-ANDROID - written by SYNWAVE-DOCS/tools/sync_ci_tools.py
cd /d "%~dp0"
python tools/synwave_ci_validate.py
if errorlevel 1 exit /b 1
call gradlew.bat -PsynwaveWear :wear:assembleDebug
if errorlevel 1 exit /b 1
call gradlew.bat test
if errorlevel 1 exit /b 1
