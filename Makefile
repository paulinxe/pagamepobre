.PHONY: dev dev-proxy dev-cert prod logs logs-list logs-date

dev:
	docker compose --profile dev up

dev-nginx: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.conf docker compose --profile dev --profile proxy up

prod: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.prod.conf docker compose --profile prod up

logs:
	docker compose exec api tail -F /var/log/pagamepobre/api.log

logs-list:
	docker compose exec api ls -lh /var/log/pagamepobre/

logs-date:
	docker compose exec api sh -c "zcat /var/log/pagamepobre/api-$(DATE).*.log.gz 2>/dev/null || echo 'No archive for $(DATE). Run: make logs-list'"

deploy/nginx/certs/privkey.pem:
	./deploy/nginx/generate-cert.sh
