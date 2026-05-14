# TLS Certificate Setup

## Self-signed (development / VM testing)

`generate-cert.sh` creates a self-signed certificate valid for `localhost`.
Run automatically via Make when needed:

    make deploy/nginx/certs/privkey.pem

Browsers will show a security warning — accept it for testing only.

## Let's Encrypt (production with a real domain)

### Prerequisites
- A domain name with an A record pointing to your VM's public IP
- Port 80 open on the VM firewall (needed for the ACME HTTP-01 challenge)
- certbot installed: `sudo apt install certbot`

### Obtain a certificate

Stop the nginx container to free port 80:

    docker compose --profile prod stop nginx-prod

Run certbot:

    sudo certbot certonly --standalone -d your-domain.example.com

Copy the certs into the repo:

    sudo cp /etc/letsencrypt/live/your-domain.example.com/fullchain.pem deploy/nginx/certs/
    sudo cp /etc/letsencrypt/live/your-domain.example.com/privkey.pem   deploy/nginx/certs/
    sudo chown $(id -u):$(id -g) deploy/nginx/certs/*.pem

Restart nginx:

    docker compose --profile prod start nginx-prod

### Renewal

Add a deploy hook so certbot automatically copies and restarts nginx after renewal:

    sudo nano /etc/letsencrypt/renewal-hooks/deploy/pagamepobre.sh

Contents (update the path to your repo):

    #!/bin/bash
    REPO=/home/youruser/pagamepobre
    cp /etc/letsencrypt/live/your-domain.example.com/fullchain.pem $REPO/deploy/nginx/certs/
    cp /etc/letsencrypt/live/your-domain.example.com/privkey.pem   $REPO/deploy/nginx/certs/
    cd $REPO && docker compose --profile prod restart nginx-prod

    sudo chmod +x /etc/letsencrypt/renewal-hooks/deploy/pagamepobre.sh

Dry-run to verify:

    sudo certbot renew --dry-run
