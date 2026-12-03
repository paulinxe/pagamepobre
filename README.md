# pagamepobre

Spanish-language PWA for splitting group expenses.

## Screenshots

| Sign up | Your groups | Group expenses |
|:---:|:---:|:---:|
| <img src="docs/screenshots/register.png" width="240" alt="Sign-up screen: password only, no email or name"> | <img src="docs/screenshots/groups.png" width="240" alt="Home screen listing the user's groups"> | <img src="docs/screenshots/group-expenses.png" width="240" alt="Group hub with the list of expenses and total"> |
| **Who owes whom** | **Members** | **Invite by QR** |
| <img src="docs/screenshots/balances.png" width="240" alt="Balances and the payments needed to settle up"> | <img src="docs/screenshots/members.png" width="240" alt="Group member roster"> | <img src="docs/screenshots/invite-qr.png" width="240" alt="QR code friends can scan to join the group"> |

**Host prerequisite: Docker only.** No JDK or Node on the host machine — every build
and dev tool runs inside containers.

---

## Quick start (development)

```bash
# 1. Copy secrets file (edit POSTGRES_PASSWORD before continuing)
cp .env.example .env

# 2. Start the full dev stack (db + api hot-reload + web Vite dev server)
docker compose --profile dev up --build
```

| Service | Host URL |
|---------|----------|
| API (Spring Boot) | http://localhost:8080 |
| API health | http://localhost:8080/actuator/health |
| Web (Vite dev) | http://localhost:3000 |
| PostgreSQL | localhost:5432 |

API config: `api/src/main/resources/application.yml` (defaults) and `application-dev.yml` (when `SPRING_PROFILES_ACTIVE=dev`). Database URL and credentials are read from `SPRING_DATASOURCE_*` — set via `.env` / Compose (see `.env.example`).

### First-time dependency prefetch (optional, speeds up `compose up`)

The dev containers download dependencies on the first run. You can pre-fetch them
into the named Docker volumes before starting:

```bash
# Pre-fetch Maven dependencies (api)
docker compose run --rm --no-deps api mvn dependency:go-offline

# Install npm packages (web)
docker compose run --rm --no-deps web npm install
```

These write into the `maven_cache` and `node_modules` named volumes respectively
and are skipped on subsequent runs.

---

## One-off scaffold commands (run inside containers — not on the host)

These commands are only needed when generating the initial Spring Boot or Vite
project. They run inside temporary containers so no JDK/Node is required on the host.

### Generate Spring Boot baseline (api/)

```bash
docker run --rm -v "$(pwd)/api:/out" curlimages/curl:latest \
  curl -sL "https://start.spring.io/starter.zip" \
    -d type=maven-project \
    -d language=java \
    -d bootVersion=4.0.4 \
    -d javaVersion=25 \
    -d packaging=jar \
    -d groupId=com.pagamepobre \
    -d artifactId=api \
    -d name=pagamepobre-api \
    -d dependencies=web,security,jdbc,postgresql,validation,actuator \
    -o /out/pagamepobre-api.zip

# Then unzip inside a JDK container and move contents into api/
docker run --rm -v "$(pwd)/api:/out" eclipse-temurin:25-jdk \
  bash -c "cd /out && jar -xf pagamepobre-api.zip && rm pagamepobre-api.zip"
```

### Generate Vite PWA baseline (web/)

**AC / architecture baseline:** greenfield scaffolds should use the official PWA
generator (React + TypeScript), run **only inside a container**:

```bash
docker run --rm -it -v "$(pwd):/workspace" -w /workspace node:22-bookworm \
  npm create @vite-pwa/pwa@latest web -- --template react-ts
```

The `--` separates npm’s args from the generator’s; without it, `--template` may not reach the CLI. If the upstream tool changes, follow the current [Vite PWA getting started](https://vite-pwa-org.netlify.app/guide/) docs (or run `npm create @vite-pwa/pwa@latest` interactively and pick **React** + **TypeScript**).

**This repository:** the committed `web/` tree was produced with an **equivalent**
path — `create-vite` (React TS) plus `vite-plugin-pwa` — so the checked-in
`package.json`, `vite.config.ts`, and PWA settings are the source of truth for
this project. Use either route for a brand-new folder; for this repo, prefer
cloning over re-running generators unless you intend to replace `web/`.

```bash
# Equivalent path (matches what is committed today)
docker run --rm -it -v "$(pwd):/workspace" -w /workspace node:22-bookworm \
  npx --yes create-vite@latest web --template react-ts

docker run --rm -v "$(pwd)/web:/workspace" -w /workspace node:22-bookworm \
  npm install --save-dev vite-plugin-pwa
```

---

## Production image builds

The Dockerfiles use the `runtime` target for slim production images (no JDK/Node
in the final image):

```bash
# Build the API runtime image
docker build --target runtime -t pagamepobre-api:latest ./api

# Build the web runtime image (nginx-unprivileged serving vite build output)
docker build --target runtime -t pagamepobre-web:latest ./web
```

The web runtime image serves static assets on port **8080** via
[`nginxinc/nginx-unprivileged`](https://hub.docker.com/r/nginxinc/nginx-unprivileged)
(UID 101, no root required).

---

## API contract reference

### `GET /api/v1/groups/{groupId}/members`

List all approved members of a group (member roster).

**Auth:** Bearer token (any approved group member).  
**Response:** `200 OK` `MemberRosterResponse`

```json
{
  "members": [
    { "id": "<uuid>", "displayName": "...", "joinedAt": "<ISO-8601 UTC>" }
  ]
}
```

Members are ordered by `joinedAt` ascending. Pending members are not included.

**Errors:**
- `401 UNAUTHORIZED` — missing or invalid Bearer
- `403 FORBIDDEN` — caller is not an approved member (includes pending users and non-members)
- `404 NOT_FOUND` — group does not exist

### `DELETE /api/v1/groups/{groupId}/expenses/{expenseId}`

Delete an expense and its participants (via `ON DELETE CASCADE`). Balances are
recomputed in the same transaction.

**Auth:** Bearer token (any approved group member).  
**Authorization:** any approved group member — no creator restriction.  
**Response:** `204 No Content`

**Errors:**
- `401 UNAUTHORIZED` — missing or invalid Bearer
- `403 FORBIDDEN` `caller_not_group_member` — caller is not an approved member of the group
- `404 NOT_FOUND` `expense_not_found` — no expense with that ID exists in the group

---

## Group name rules (product decision — do not deviate)

- Whitespace is trimmed before validation and before persisting.
- Trimmed length: **2–50 characters**.
- Allowed characters: any printable Unicode — letters, digits, spaces, punctuation. This covers Spanish ñ, accents, and emoji naturally.
- Violating these constraints returns `400 VALIDATION_ERROR` from the API; the web form mirrors the same rules client-side.

Manual API check (requires a registered access token):

```bash
# Create a group
curl -i -X POST http://localhost:8080/api/v1/groups \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Viaje a Roma","displayName":"Paulo"}'

# Fetch the group (201 response contains the id)
curl -i http://localhost:8080/api/v1/groups/<group-uuid> \
  -H "Authorization: Bearer <access_token>"
```

## Manual smoke verification

After `docker compose --profile dev up --build`:

1. **Database** — `docker compose ps` shows `db` as healthy (green).
2. **API health** — `curl http://localhost:8080/actuator/health` returns `{"status":"UP"}`.
3. **Web shell** — open http://localhost:3000 in a browser; the Vite PWA shell loads.

### Web: Create group (Story 2.1)

1. Open http://localhost:3000 in a browser and register a new user (or log in if already registered).
2. Navigate to `/groups/new` — verify the create group form shows:
   - Label "Nombre del grupo" above a text input
   - Label "Tu nombre en el grupo" above a text input
   - "Crear grupo" button (primary)
   - "Cancelar" button (secondary)
3. Fill in a group name (e.g. "Viaje a Roma") and a display name (e.g. "Paulo"), click "Crear grupo".
4. Verify you are redirected to `/groups/:id` with the group name displayed prominently.
5. Verify the group hub shows placeholder sections: "Invitar amigos", "Miembros", "Gastos" (each says "Próximamente").
6. Verify the DB has a `groups` row and a `group_members` row with `status = 'approved'` and `display_name` matching your input.
   ```bash
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM groups;"
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM group_members;"
   ```
7. Try submitting with an empty group name — verify a Spanish error is shown inline.
8. Try submitting with a 1-character name — verify "El nombre debe tener al menos 2 caracteres" is shown.
9. Navigate to `/groups/nonexistent-uuid` — verify you are redirected to `/` with a notification.

### Web: Group member roster (Story 2.6)

Prerequisites: two browsers / incognito sessions (User A = creator, User B = approved member).

(a) **Create group and join**
1. As User A, create a group.
2. In a second session, register User B, copy the invite link from the group hub, and submit a join request.
3. As User A, approve User B's request.

(b) **Member count on hub**
1. As User A, reload the group hub (`/groups/:id`) — verify the text "Ver miembros (2)" appears below the pending banner area.
2. Verify the entry has a users icon and a right arrow.

(c) **Roster page**
1. Tap "Ver miembros (2)" — verify the roster page loads at `/groups/:id/members` with heading "Miembros del grupo".
2. Verify both User A and User B are listed by their display names.
3. Verify the list shows each member on a separate row with no action buttons.

(d) **No pending members**
1. In a third session, register User C and submit a join request (do not approve).
2. As User A, open the roster again — verify User C does not appear in the list.

(e) **Approved member sees same roster**
1. As User B (approved member), open the group hub — verify "Ver miembros (2)" is visible.
2. Tap it — verify the same roster is shown with User A and User B listed.

(f) **Error handling**
1. Disconnect the API container briefly and try to load the roster — verify an inline Spanish error with a "Reintentar" button is shown.
2. Reconnect the API, tap "Reintentar" — verify the list reloads.

### Web: Pending inbox — approve & decline (Story 2.5)

Prerequisites: two browsers / incognito sessions (User A = creator, User B = pending member).

(a) **Pending banner on hub**
1. As User A, create a group.
2. In a second session, register User B, copy the invite link from the group hub, and submit a join request.
3. As User A, reload the group hub (`/groups/:id`) — verify an amber banner appears with the text "1 solicitud pendiente" and a clock icon.
4. Verify the banner is tappable and navigates to `/groups/:id/pending`.

(b) **Pending list page**
1. Tap the banner — verify the pending list page loads with heading "Solicitudes pendientes".
2. Verify User B's display name and request date are shown in the list.
3. Verify each row has "Aprobar" (primary) and "Rechazar" (secondary) buttons.

(c) **Approve flow**
1. Tap "Aprobar" for User B — verify the button shows "…" while loading.
2. On success, verify a toast "Miembro aprobado." appears and the row is removed.
3. Navigate back to the group hub — verify the amber banner is hidden (count is 0).

(d) **Decline flow**
1. Have a third user (User C) request membership via the same invite link.
2. As User A, open the pending list again and tap "Rechazar" for User C.
3. Verify a toast "Solicitud rechazada." appears and the row is removed.

(e) **Non-creator member sees banner**
1. As User B (now approved), open the group hub — verify the banner is not shown (count is 0).
2. Have a fourth user (User D) request membership.
3. As User B, reload the group hub — verify the banner shows "1 solicitud pendiente" (all approved members see it).

(f) **Error handling**
1. Disconnect the API container briefly and try to load the pending list — verify an inline Spanish error with a "Reintentar" button is shown.
2. Reconnect the API, tap "Reintentar" — verify the list reloads.

### Web: Invite share affordances — QR display (Story 2.7)

Prerequisites: a registered user and an existing group (any approved member can trigger this).

(a) **QR button visible**
1. Open the group hub (`/groups/:id`) as an approved member.
2. Verify the bottom action bar contains a "Mostrar QR" button with a QR-code icon.

(b) **QR sheet opens**
1. Tap "Mostrar QR" — verify a bottom sheet opens titled "Código QR de invitación".
2. Verify the sheet shows a QR code image after a brief loading state.

(c) **QR payload matches invite URL**
1. Scan the QR code with a phone camera — verify it opens the same URL pattern as `origin/join/{token}`.

(d) **Lazy fetch before copy**
1. In a fresh session, open a group hub and tap "Mostrar QR" **before** tapping "Copiar enlace".
2. Verify the QR still renders correctly (lazy fetch works).

(e) **QR cached on reopen**
1. Close the QR sheet (tap "Cerrar"), then reopen it.
2. Verify the QR displays instantly without a network request or regeneration delay.

(f) **Sheet dismiss**
1. With the QR sheet open, tap "Cerrar" — verify the sheet dismisses cleanly.

---

### Web: Add expense with payer, participants, and balance snapshot (Story 3.1-web)

Prerequisites: two browsers / incognito sessions with approved members in the same group (User A = creator, User B = approved member). The API backend for Story 3.1-api must be deployed and `POST /api/v1/groups/{groupId}/expenses` must respond with `201 Created`.

(a) **Open sheet and default payer**
1. As User A, open the group hub (`/groups/:id`).
2. Tap **"Añadir gasto"** — verify a bottom sheet opens with:
   - Title "Añadir gasto" and a "Cancelar" button in the header.
   - "Importe" field with numeric keyboard hint.
   - "Pagado por" dropdown pre-selected to User A (labeled with "Tú").
   - "Participantes" list with all approved members; User A is pre-checked and disabled.
   - "Descripción" field (optional).

(b) **Submit expense as authenticated user**
1. Enter amount "10,50", ensure User A is payer, select User B as additional participant.
2. Tap **"Añadir gasto"** — verify the button shows "…" while loading.
3. On success, verify a toast **"Gasto añadido"** appears, the sheet closes, and the hub remains on `/groups/:id`.

(c) **Submit expense on behalf of another member**
1. Open the sheet again, change "Pagado por" to User B.
2. Enter amount "25,00", ensure both User A and User B are selected as participants.
3. Submit — verify `201` response.
4. Check the database: `expenses` row has `payer_id` = User B's UUID (not the authenticated user).

(d) **Database consistency**
1. After submitting at least one expense, verify in the database:
   ```bash
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM expenses;"
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM expense_participants;"
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM balance_snapshots;"
   ```
2. Verify `balance_snapshots` net balances sum to 0 for the group.

(e) **Client-side validation — participants**
1. Open the sheet, select only the payer (uncheck all others).
2. Tap **"Añadir gasto"** — verify inline validation error "Selecciona al menos un participante." appears and no API call is made.

(f) **Client-side validation — amount**
1. Open the sheet, enter amount "0" or leave it empty.
2. Tap **"Añadir gasto"** — verify inline validation error "El importe debe ser mayor que 0." appears and no API call is made.

(g) **Roster filters pending members**
1. In a third session, register User C and submit a join request (do not approve).
2. As User A, open the expense sheet — verify User C does **not** appear in the payer dropdown or participant list.

(h) **Form reset on reopen**
1. Open the sheet, enter amount "5,00", change payer to User B.
2. Close the sheet (tap "Cancelar" or dismiss).
3. Reopen the sheet — verify the amount field is empty and the payer has reset to User A (the current user).

---

## Container image choices

| Role | Image | Notes |
|------|-------|-------|
| PostgreSQL | `postgres:17` | Pin to major; review on each Postgres minor LTS cycle |
| API build/dev | `maven:3-eclipse-temurin-25` | Temurin JDK 25 + Maven 3 |
| API runtime | `eclipse-temurin:25-jre` | JRE only, UID 10001 (non-root) |
| Web build/dev | `node:22-bookworm` | Node 22 LTS (Active LTS) |
| Web runtime | `nginxinc/nginx-unprivileged:stable-alpine` | UID 101, port 8080 (non-root) |

### Upgrade policy

- **postgres:17** — update to `postgres:18` (or next LTS) when upstream support ends
  for 17 and after running migration tests locally.
- **eclipse-temurin / node** — follow Adoptium and Node.js LTS release calendars;
  update base image tags in both Dockerfiles in the same PR.

### Non-root execution

Both `api` and `web` processes run as a dedicated non-root user in **dev and
runtime** stages:

- **api** — UID/GID `10001` (`app` group); Maven cache at `/home/app/.m2` (named
  volume), build output at `/var/maven-target` (named volume; not under the
  `./api` bind mount so Maven can always create `classes/`).
- **web** — UID `1000` (`node` user, built into the Node image) in dev; UID `101`
  (nginx-unprivileged default) in production serving.
- **db** — official `postgres` image already runs as the unprivileged `postgres` user.

---

## Repository layout

```
.
├── docker-compose.yml        # dev stack (--profile dev) + db always-on
├── .env.example              # variable reference — copy to .env, never commit .env
├── README.md
├── .gitignore
├── api/                      # Spring Boot Maven project
│   ├── Dockerfile            # multi-stage: builder → dev → runtime
│   └── src/main/resources/db/migration/   # Flyway migrations
└── web/                      # Vite PWA React-TS project
    └── Dockerfile            # multi-stage: builder → dev → runtime
```
