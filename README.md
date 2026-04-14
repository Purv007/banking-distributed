<![CDATA[<div align="center">

# ⬡ Distributed Banking System

**A fault-tolerant, load-balanced banking application built with Java RMI**

[![Java](https://img.shields.io/badge/Java-17%2B-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![RMI](https://img.shields.io/badge/Java_RMI-Distributed-007396?style=for-the-badge&logo=java&logoColor=white)](#)
[![ZeroTier](https://img.shields.io/badge/ZeroTier-Ready-FFB500?style=for-the-badge&logo=zerotier&logoColor=white)](https://zerotier.com/)
[![License](https://img.shields.io/badge/License-MIT-green?style=for-the-badge)](#license)

A distributed client-server banking system demonstrating **load balancing**, **heartbeat monitoring**, and **automatic failover** across multiple networked machines using Java RMI and Swing GUIs.

---

</div>

## 📋 Table of Contents

- [Overview](#-overview)
- [Features](#-features)
- [Architecture](#-architecture)
- [Tech Stack](#-tech-stack)
- [Prerequisites](#-prerequisites)
- [Getting Started](#-getting-started)
- [Usage](#-usage)
- [Networking & ZeroTier](#-networking--zerotier)
- [Project Structure](#-project-structure)
- [Port Reference](#-port-reference)
- [Demo Accounts](#-demo-accounts)
- [Troubleshooting](#-troubleshooting)
- [License](#license)

---

## 🔍 Overview

This project implements a **distributed banking system** where a server node exposes banking services over Java RMI, and one or more clients connect remotely to perform transactions. The system is designed to work across machines on a local network or over the internet via [ZeroTier](https://zerotier.com/), showcasing core distributed systems concepts:

| Concept | Implementation |
|---|---|
| **Remote Procedure Calls** | Java RMI with fixed export ports |
| **Load Balancing** | Client-side round-robin across two transaction nodes |
| **Fault Tolerance** | Heartbeat monitoring with automatic failover |
| **Security** | SHA-256 password hashing, account lockout after 5 failed attempts |
| **Concurrency** | Thread-safe database with `ConcurrentHashMap` and `synchronized` methods |

---

## ✨ Features

### Server
- 🖥️ Dark-themed Swing GUI with live transaction log
- 📊 Real-time stats dashboard (uptime, transaction count, open ports)
- ⚙️ Configurable hostname/IP and RMI registry port
- 🔐 Four RMI services exported on fixed ports for firewall compatibility

### Client
- 🌐 Multi-server connection manager — add, remove, and ping servers
- 🔄 **Round-robin load balancing** between `TransactionService1` and `TransactionService2`
- 💓 **Heartbeat monitoring** — pings the server every 3 seconds with visual status indicator
- 🔀 **Automatic failover** — after 3 missed heartbeats, the client switches to the next healthy server
- 🏦 Full banking operations: deposit, withdraw, transfer, balance check, transaction history
- 📝 User registration with configurable initial balance
- 🔒 Login with brute-force protection (5 attempts → 60-second lockout)

---

## 🏗️ Architecture

```
┌──────────────────────────────────────────────────────────────────┐
│                        SERVER NODE                               │
│                                                                  │
│   RMI Registry (port 1099)                                       │
│     ├── HeartbeatService    → HeartbeatServiceImpl   (port 1200) │
│     ├── AuthService         → AuthServiceImpl        (port 1201) │
│     ├── TransactionService1 → TransactionServiceImpl (port 1202) │
│     └── TransactionService2 → TransactionServiceImpl (port 1203) │
│                                                                  │
│   Shared: BankDatabase (thread-safe, in-memory)                  │
└──────────────────────────────────────────────────────────────────┘
         ▲              ▲              ▲
         │   RMI/TCP    │   RMI/TCP    │   RMI/TCP
         │              │              │
    ┌────┴────┐   ┌─────┴────┐   ┌────┴────┐
    │ Client  │   │ Client   │   │ Client  │
    │ (Swing) │   │ (Swing)  │   │ (Swing) │
    └─────────┘   └──────────┘   └─────────┘

    ─── Load Balancing: clients alternate between Service1 & Service2 ───
    ─── Failover: clients auto-switch if a server becomes unreachable  ───
```

### Service Responsibilities

| Service | Port | Role |
|---|---|---|
| **HeartbeatService** | 1200 | Liveness probe — clients poll every 3s; 3 consecutive failures trigger failover |
| **AuthService** | 1201 | Login (with lockout), registration, user existence checks |
| **TransactionService1** | 1202 | Deposit, withdraw, transfer, balance, history (load-balanced node 1) |
| **TransactionService2** | 1203 | Same operations (load-balanced node 2) |

---

## 🛠️ Tech Stack

- **Language:** Java 17+
- **Distribution:** Java RMI (Remote Method Invocation)
- **UI Framework:** Java Swing
- **Security:** SHA-256 hashing (`java.security.MessageDigest`)
- **Concurrency:** `ConcurrentHashMap`, `CopyOnWriteArrayList`, `AtomicLong`, `synchronized`
- **Networking:** ZeroTier-compatible (fixed RMI export ports)

---

## 📦 Prerequisites

- **Java JDK 17** or later — [Download](https://adoptium.net/)
- *(Optional)* [ZeroTier](https://zerotier.com/) for cross-network connectivity

Verify your installation:

```bash
java -version
javac -version
```

---

## 🚀 Getting Started

### 1. Clone the Repository

```bash
git clone https://github.com/<your-username>/DistributedBank.git
cd DistributedBank
```

### 2. Compile

**Windows:**
```
compile.bat
```

**Linux / macOS:**
```bash
chmod +x compile.sh
./compile.sh
```

All `.class` files are output to the `out/` directory.

### 3. Start the Server

**Windows:**
```
run_server.bat
```

**Linux / macOS:**
```bash
chmod +x run_server.sh
./run_server.sh
```

A Swing window will appear. Configure the **Server Name**, **Hostname / IP**, and **RMI Registry Port** (default `1099`), then click **▶ Start Server**.

### 4. Start the Client

**Windows:**
```
run_client.bat
```

**Linux / macOS:**
```bash
chmod +x run_client.sh
./run_client.sh
```

---

## 💡 Usage

### Client Workflow

```
┌─────────────┐      ┌─────────────┐      ┌──────────────┐
│  CONNECTION  │ ───▶ │    LOGIN     │ ───▶ │  DASHBOARD   │
│  Add servers │      │  or Register │      │  Banking ops │
│  Ping & test │      │              │      │  Live status │
└─────────────┘      └─────────────┘      └──────────────┘
```

1. **Connection Screen** — Add one or more server IPs (localhost, LAN, or ZeroTier). Click **Ping All** to verify connectivity, then select a server and click **Connect →**.

2. **Login / Register** — Log in with existing credentials or create a new account with an initial balance.

3. **Dashboard** — Perform transactions through the tabbed interface:
   - **Deposit** — Add funds to your account
   - **Withdraw** — Remove funds (with insufficient-funds protection)
   - **Transfer** — Send money to another user by username
   - **History** — View timestamped transaction history
   - **Servers** — Monitor the live status of all servers in your cluster, or trigger a manual failover

---

## 🌐 Networking & ZeroTier

This system uses **fixed RMI export ports** (instead of random ephemeral ports), making it fully compatible with ZeroTier, ngrok, or any TCP port-forwarding setup.

### Setup for Multi-Machine Deployment

1. **Install [ZeroTier](https://zerotier.com/)** on all machines (server + clients).
2. **Create a ZeroTier network** and have all machines join it.
3. **Note your ZeroTier IP** (usually `10.147.x.x`).
4. **Open the required ports** in your firewall:
   - `1099` — RMI Registry
   - `1200` — HeartbeatService
   - `1201` — AuthService
   - `1202` — TransactionService1
   - `1203` — TransactionService2
5. **On the server**, enter your ZeroTier IP in the "Hostname / IP" field before starting.
6. **On clients**, add the server's ZeroTier IP to the server list and connect.

> [!TIP]
> You can add multiple server IPs to a single client for redundancy. If the primary server goes down, the client will automatically failover to the next reachable server in the list.

---

## 📁 Project Structure

```
DistributedBank/
├── src/
│   ├── AuthService.java              # RMI interface — authentication
│   ├── AuthServiceImpl.java          # Login, registration, lockout logic
│   ├── BankClientGUI.java            # Swing client (connection, login, dashboard)
│   ├── BankDatabase.java             # Thread-safe in-memory database
│   ├── BankServer.java               # Swing server launcher & UI
│   ├── HeartbeatService.java         # RMI interface — liveness probe
│   ├── HeartbeatServiceImpl.java     # Ping/pong with uptime tracking
│   ├── TransactionService.java       # RMI interface — banking operations
│   └── TransactionServiceImpl.java   # Deposit, withdraw, transfer, history
├── out/                              # Compiled .class files (generated)
├── compile.bat                       # Windows build script
├── compile.sh                        # Linux/macOS build script
├── run_server.bat                    # Windows — launch server
├── run_server.sh                     # Linux/macOS — launch server
├── run_client.bat                    # Windows — launch client
├── run_client.sh                     # Linux/macOS — launch client
└── README.md
```

---

## 🔌 Port Reference

| Port | Service | Protocol | Purpose |
|------|---------|----------|---------|
| `1099` | RMI Registry | TCP | Service name registry & lookup |
| `1200` | HeartbeatService | TCP | Client health-check polling (every 3s) |
| `1201` | AuthService | TCP | Login, registration, user queries |
| `1202` | TransactionService1 | TCP | Banking operations (load-balanced node 1) |
| `1203` | TransactionService2 | TCP | Banking operations (load-balanced node 2) |

> [!IMPORTANT]
> All five ports must be open in your firewall for remote clients to connect successfully.

---

## 👤 Demo Accounts

The server pre-loads four demo accounts on startup:

| Username | Password | Initial Balance |
|----------|----------|-----------------|
| `purv` | `1234` | $10,000.00 |
| `user1` | `pass1` | $5,000.00 |
| `alice` | `alice1` | $2,500.00 |
| `bob` | `bob123` | $7,500.00 |

---

## 🔧 Troubleshooting

| Problem | Solution |
|---|---|
| `Connection refused` on remote client | Ensure ports 1099, 1200–1203 are open in the server's firewall. Verify the server's hostname/IP matches what the client is connecting to. |
| Client can't find services after connecting | The server must be started **before** the client connects. Check the server log for `is ONLINE`. |
| `Address already in use` on server start | Another process (or previous server instance) is using port 1099. Close it or change the port. |
| ZeroTier clients timeout | Confirm both machines are on the same ZeroTier network and can ping each other. Ensure `java.rmi.server.hostname` is set to the ZeroTier IP (the server GUI does this automatically). |
| Account locked after failed logins | Wait 60 seconds. The lockout resets automatically. |
| Data lost after server restart | The database is **in-memory only**. All accounts and transactions reset on restart. Demo accounts reload automatically. |

---

## License

This project is available under the [MIT License](LICENSE).

---

<div align="center">

**Built with ☕ Java RMI · Swing · Distributed Systems**

</div>
]]>
