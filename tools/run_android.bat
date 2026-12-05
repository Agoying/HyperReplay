@echo off
chcp 65001 >nul
set PYTHONIOENCODING=utf-8
set PYTHONUTF8=1
"C:\Users\ljh15\AppData\Local\Programs\Python\Python311\python.exe" "E:\GitHub\My-codes\VS Code\HyperReplay\tools\android.py" > "E:\GitHub\My-codes\VS Code\HyperReplay\android_run.log" 2>&1
exit /b %ERRORLEVEL%
