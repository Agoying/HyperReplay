@echo off
setlocal
cd /d "E:\GitHub\My-codes\VS Code\Android Root"
call adb.bat devices -l > "E:\GitHub\My-codes\VS Code\HyperReplay\tools\device.txt" 2>&1
call adb.bat shell getprop ro.product.model >> "E:\GitHub\My-codes\VS Code\HyperReplay\tools\device.txt" 2>&1
call adb.bat shell getprop ro.build.version.release >> "E:\GitHub\My-codes\VS Code\HyperReplay\tools\device.txt" 2>&1
call adb.bat shell getprop ro.build.version.sdk >> "E:\GitHub\My-codes\VS Code\HyperReplay\tools\device.txt" 2>&1
call adb.bat shell getprop ro.mi.os.version.name >> "E:\GitHub\My-codes\VS Code\HyperReplay\tools\device.txt" 2>&1
call adb.bat shell getprop ro.mi.os.version.incremental >> "E:\GitHub\My-codes\VS Code\HyperReplay\tools\device.txt" 2>&1
endlocal
