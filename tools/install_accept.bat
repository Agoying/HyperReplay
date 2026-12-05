@echo off
cd /d "E:\GitHub\My-codes\VS Code\HyperReplay"
start "" /b "C:\Users\ljh15\AppData\Local\Programs\Python\Python311\python.exe" "tools\android.py" > "install_bg.log" 2>&1
timeout /t 2 /nobreak >nul
"E:\GitHub\My-codes\VS Code\Android Root\platform-tools\adb.exe" shell input tap 380 2550
timeout /t 3 /nobreak >nul
"E:\GitHub\My-codes\VS Code\Android Root\platform-tools\adb.exe" exec-out screencap -p > "screen_after_install.png"
"E:\GitHub\My-codes\VS Code\Android Root\platform-tools\adb.exe" shell pm path com.hyperreplay > "install_result.txt" 2>&1
