# Production Deployment Runbook

## First deploy (fresh VM)

- [ ] Provision a VM with ≥ 4 GB RAM running Ubuntu 22.04 or 24.04
- [ ] SSH into the VM
- [ ] Follow `deploy/VM-SETUP.md`: install Docker and configure the firewall (ports 22/80/443 only)
- [ ] Clone the repo: `git clone <repo-url> pagamepobre && cd pagamepobre`
- [ ] Copy the production env template: `cp .env.prod.example .env`
- [ ] Generate and fill in the three secrets:
  - `POSTGRES_PASSWORD`: `openssl rand -base64 24`
  - `JWT_SECRET`: `openssl rand -hex 32`
  - `CORS_ALLOWED_ORIGINS`: your domain, e.g. `https://pagamepobre.example.com` (use `https://localhost` for an initial smoke test with the self-signed cert)
  - Edit: `nano .env`
- [ ] *(Optional — skip for initial smoke test)* Obtain a real TLS cert and place it in `deploy/nginx/certs/` — see `deploy/TLS.md`
- [ ] Run the bootstrap script: `./deploy/bootstrap.sh`
- [ ] Verify: `curl -k https://localhost/api/actuator/health` → `{"status":"UP"}`
- [ ] Verify the SPA loads: open `https://<VM-IP>` in a browser
- [ ] Set up the daily backup cron — see `deploy/BACKUP.md`
- [ ] *(When you have a real domain)* Update `CORS_ALLOWED_ORIGINS` in `.env`, get a real cert (`deploy/TLS.md`), update `server_name` in `deploy/nginx/api.prod.conf`, restart nginx: `docker compose --profile prod restart nginx-prod`

## Subsequent deploys (updating to a new version)

- [ ] SSH into the VM and `cd pagamepobre`
- [ ] Pull latest code: `git pull`
- [ ] Run the bootstrap script again: `./deploy/bootstrap.sh`
  - Rebuilds only changed images
  - Runs any new Flyway migrations
  - Restarts only containers whose image changed

## Useful commands once running

```bash
# Live API logs
make logs

# All container status and memory usage
docker compose --profile prod ps
docker stats --no-stream

# Manual database backup
make db-backup

# Stop everything
docker compose --profile prod down

# Apply a new migration without full redeploy
make migrate
```

## If something goes wrong

```bash
# Tail last 100 lines from the API container
docker compose --profile prod logs api-prod --tail 100

# Restart a single service
docker compose --profile prod restart api-prod

# Full restart of the stack
docker compose --profile prod down && make prod
```
