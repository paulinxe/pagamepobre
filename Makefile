.PHONY: dev dev-proxy dev-cert prod

dev:
	docker compose --profile dev up

dev-nginx: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.conf docker compose --profile dev --profile proxy up

prod: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.prod.conf docker compose --profile prod up

deploy/nginx/certs/privkey.pem:
	./deploy/nginx/generate-cert.sh
