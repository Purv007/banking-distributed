#!/bin/bash
echo "==============================================="
echo " Distributed Banking System — SERVER"
echo "==============================================="
echo " A Swing window will open."
echo " Enter your hostname (or ZeroTier IP) and click Start."
echo " Required open ports: 1099, 1200, 1201, 1202, 1203"
echo "==============================================="
java -cp out BankServer
