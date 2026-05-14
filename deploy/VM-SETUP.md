# VM Setup Guide

One-time setup for a fresh VM before running `./deploy/bootstrap.sh`.
Tested on Ubuntu 22.04 / 24.04.

## 0. Create a non-root user (do everything as this user from now on)

If your cloud provider created a default user (e.g. `ubuntu` on Oracle/AWS/Azure), skip to step 1 and replace every `$USER` below with that username.

If you are logged in as `root`, create a dedicated deploy user, give it sudo, and switch to it:

    useradd -m -s /bin/bash -G sudo deploy
    passwd deploy          # set a strong password
    su - deploy

From now on **run every command as this user** (or reconnect via `ssh deploy@<vm-ip>`).

> ⚠️ **Do not clone the repo or run Docker as root.** File ownership in bind mounts will be wrong, and secrets in `.env` will be readable by root-only processes.

## 1. Install Docker

    curl -fsSL https://get.docker.com | sh
    sudo usermod -aG docker $USER
    newgrp docker          # apply group without logout
    docker --version       # verify

Docker Compose V2 is bundled — use `docker compose` (not `docker-compose`).

## 2. Configure the firewall

Only three ports need to be reachable from the internet:

| Port | Protocol | Purpose |
|------|----------|---------|
| 22   | TCP      | SSH     |
| 80   | TCP      | HTTP (redirects to HTTPS) |
| 443  | TCP      | HTTPS   |

Everything else — including 8080 (API direct) and 5432 (PostgreSQL) — must be blocked.

### Option A — UFW (Ubuntu firewall, recommended)

    sudo ufw default deny incoming
    sudo ufw default allow outgoing
    sudo ufw allow 22/tcp
    sudo ufw allow 80/tcp
    sudo ufw allow 443/tcp
    sudo ufw enable
    sudo ufw status    # verify

### Option B — Cloud provider security group

If your VM is on AWS/GCP/DigitalOcean/Hetzner, configure the security group or
firewall rules in the provider's console to allow only 22/80/443 inbound.
UFW and a cloud firewall can coexist — both are recommended for defence in depth.

**Note on Docker and UFW**: Docker bypasses UFW by writing iptables rules directly.
Ports published with `ports:` in `docker-compose.yml` may be exposed externally even
if UFW blocks them. In this project:
- Port 5432 is bound to `127.0.0.1` only (`"127.0.0.1:5432:5432"`) — Docker cannot
  expose it externally regardless of UFW.
- Ports 80/443 are intentionally public.
- Port 8080 (`api-prod`) has no `ports:` mapping at all — unreachable from outside.
A cloud firewall (Option B) is the safest layer for blocking unexpected Docker exposures.

## 3. Clone the repo

Run this from your home directory (e.g. `/home/deploy` or `/home/ubuntu`). All paths in this guide and in `deploy/RUNBOOK.md` are relative to the repo root.

    cd ~
    git clone <your-repo-url> pagamepobre
    cd pagamepobre

> 💡 The cron jobs in `deploy/BACKUP.md` and the certbot renewal hook in `deploy/TLS.md` both assume the repo lives at `~/pagamepobre`. If you clone elsewhere, update those paths.

## 4. Continue with bootstrap

    cp .env.prod.example .env
    nano .env          # fill in POSTGRES_PASSWORD, JWT_SECRET, CORS_ALLOWED_ORIGINS
    ./deploy/bootstrap.sh
