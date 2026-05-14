.PHONY: dev dev-nginx dev-cert prod prod-build web-build migrate logs logs-list logs-date db-backup

dev:
	docker compose --profile dev up

dev-nginx: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.conf docker compose --profile dev --profile proxy up

prod: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.prod.conf docker compose --profile prod up -d

web-build:
	docker build \
	  --target builder \
	  --build-arg VITE_API_BASE=$${VITE_API_BASE:-} \
	  -t pagamepobre-web-builder ./web
	mkdir -p web-dist
	docker run --rm \
	  -v $(shell pwd)/web-dist:/output \
	  pagamepobre-web-builder \
	  sh -c "cp -r /build/dist/. /output/"

prod-build:
	docker compose --profile prod build api-prod

migrate:
	docker compose up -d db
	docker build --target builder -t pagamepobre-migrator ./api
	docker run --rm \
	  --network pagamepobre_default \
	  --env-file .env \
	  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/$${POSTGRES_DB:-pagamepobre} \
	  -e SPRING_DATASOURCE_USERNAME=$${POSTGRES_USER:-pagamepobre} \
	  -e SPRING_DATASOURCE_PASSWORD=$${POSTGRES_PASSWORD} \
	  pagamepobre-migrator \
	  mvn -f /build/pom.xml flyway:migrate

logs:
	@docker compose ps api-prod | grep -q "running" && \
	  docker compose exec api-prod tail -F /var/log/pagamepobre/api.log || \
	  docker compose exec api tail -F /var/log/pagamepobre/api.log

logs-list:
	@docker compose ps api-prod | grep -q "running" && \
	  docker compose exec api-prod ls -lh /var/log/pagamepobre/ || \
	  docker compose exec api ls -lh /var/log/pagamepobre/

logs-date:
	@docker compose ps api-prod | grep -q "running" && \
	  docker compose exec api-prod sh -c "zcat /var/log/pagamepobre/api-$$(DATE).*.log.gz 2>/dev/null || echo 'No archive for $$(DATE). Run: make logs-list'" || \
	  docker compose exec api sh -c "zcat /var/log/pagamepobre/api-$$(DATE).*.log.gz 2>/dev/null || echo 'No archive for $$(DATE). Run: make logs-list'"

db-backup:
	mkdir -p backups
	docker compose exec -T db pg_dump -U $${POSTGRES_USER:-pagamepobre} $${POSTGRES_DB:-pagamepobre} \
	  > backups/db-$$(date +%Y-%m-%dT%H-%M-%S).sql
	@echo "Backup written to backups/"
	@find backups -name "db-*.sql" -mtime +7 -delete && echo "Old backups pruned"

deploy/nginx/certs/privkey.pem:
	./deploy/nginx/generate-cert.sh
