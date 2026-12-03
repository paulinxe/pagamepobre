# pagamepobre — OpenCode Context

## Build tooling

- **Maven is not installed locally.** The `mvn` CLI is unavailable on the host.
- Maven runs inside the `pagamepobre-api` Docker container.
- To run Maven commands use `docker exec pagamepobre-api-1 mvn <args>` from the repo root.
- Example: `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml test`

## Frontend / Node.js tooling

- **npm and npx commands must run inside the web container**, not on the host machine.
- The web container is `pagamepobre-web-1`.
- To run npm/npx commands use `docker exec pagamepobre-web-1 npm <args>` or `docker exec pagamepobre-web-1 npx <args>` from the repo root.
- Example: `docker exec pagamepobre-web-1 npm install`

## Database migrations

- **Flyway does NOT auto-migrate at Spring Boot startup** in this project (including during tests). The Flyway Maven plugin is used instead.
- After adding a new migration file, apply it by running inside the container: `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate`
- The plugin reads `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` from the container environment — no extra flags needed.
- Failure to run this before tests causes `@BeforeEach` truncations to fail with "relation does not exist".

## Testing strategy

- **Default to endpoint (functional) tests** — test the full HTTP request/response cycle against the real DB. Unit tests are only justified for edge cases that are impractical to exercise through an endpoint (e.g. isolated crypto logic).
- **Test methods use snake_case** (e.g. `happy_path_returns_201_with_uuid`). Java allows this in test classes and it reads more naturally as a sentence.
- Integration tests run against the **dev DB** (`pagamepobre-db-1`) — Testcontainers is intentionally not used.
- Endpoint test files live under `src/test/java/com/pagamepobre/api/functional/` and are organized by feature (e.g. `functional/auth/controller/`).
- Endpoint tests use `@BeforeEach` to truncate all tables for a clean slate — no `@Transactional` rollback, because we need committed rows to verify DB side-effects.
- Tests must run **serially** (no parallel execution) because they share the same database.
