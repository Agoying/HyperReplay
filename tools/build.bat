@echo off
chcp 65001 >nul
set PYTHONIOENCODING=utf-8
"C:\Users\ljh15\AppData\Local\Programs\Python\Python311\python.exe" "E:\GitHub\My-codes\VS Code\HyperReplay\tools\build_apk.py" > "E:\GitHub\My-codes\VS Code\HyperReplay\build.log" 2>&1
exit /b %ERRORLEVEL%
