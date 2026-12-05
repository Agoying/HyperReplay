@echo off
cd /d "E:\GitHub\My-codes\VS Code\HyperReplay"
call "tools\build.bat"
echo BUILD_EXIT=%ERRORLEVEL% > "build_done.txt"
