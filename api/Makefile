.PHONY: migrate test

migrate:
	docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate

test:
	docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml test
