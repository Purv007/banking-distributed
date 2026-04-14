@echo off
echo ===============================================
echo  Distributed Banking System — Compile
echo ===============================================

if not exist out mkdir out

javac -d out src\AuthService.java src\TransactionService.java src\HeartbeatService.java src\BankDatabase.java src\HeartbeatServiceImpl.java src\AuthServiceImpl.java src\TransactionServiceImpl.java src\BankServer.java src\BankClientGUI.java

if %ERRORLEVEL% == 0 (
    echo.
    echo  [OK] Compiled successfully to out\
    echo  Run run_server.bat to start the server.
    echo  Run run_client.bat to start the client.
) else (
    echo  [ERROR] Compilation failed. Check errors above.
)
echo ===============================================
pause
