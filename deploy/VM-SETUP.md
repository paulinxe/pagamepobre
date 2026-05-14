# VM Setup Guide

One-time setup for a fresh VM before running `./deploy/bootstrap.sh`.
Tested on Ubuntu 22.04 / 24.04.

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

    git clone <your-repo-url> pagamepobre
    cd pagamepobre

## 4. Continue with bootstrap

    cp .env.prod.example .env
    nano .env          # fill in POSTGRES_PASSWORD, JWT_SECRET, CORS_ALLOWED_ORIGINS
    ./deploy/bootstrap.sh
