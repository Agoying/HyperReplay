@echo off
chcp 65001 >nul
set TMP=E:\GitHub\My-codes\VS Code\Android Root\logs\tmp
set TEMP=%TMP%
if not exist "%TMP%" mkdir "%TMP%"
"E:\GitHub\My-codes\VS Code\Android Root\platform-tools\adb.exe" %* > "E:\GitHub\My-codes\VS Code\HyperReplay\adb.log" 2>&1
echo EXIT=%ERRORLEVEL% >> "E:\GitHub\My-codes\VS Code\HyperReplay\adb.log"
exit /b %ERRORLEVEL%
