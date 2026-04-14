#!/bin/bash
echo "==============================================="
echo " Distributed Banking System — Compile"
echo "==============================================="

mkdir -p out

javac -d out src/AuthService.java src/TransactionService.java src/HeartbeatService.java \
            src/BankDatabase.java src/HeartbeatServiceImpl.java src/AuthServiceImpl.java \
            src/TransactionServiceImpl.java src/BankServer.java src/BankClientGUI.java

if [ $? -eq 0 ]; then
    echo ""
    echo " [OK] Compiled successfully to out/"
    echo " Run ./run_server.sh to start the server."
    echo " Run ./run_client.sh to start the client."
else
    echo " [ERROR] Compilation failed."
fi
echo "==============================================="
