# pagamepobre API

Spring Boot 4 JSON API for the pagamepobre expense-splitting app.

## Running locally

Start the full stack with Docker Compose:

```bash
cp .env.example .env     # fill in real values
docker compose --profile dev up
```

The API starts on `http://localhost:8080`.
The dev profile sets `COOKIE_SECURE=false` so the refresh cookie works over plain HTTP.

## Environment variables

| Variable               | Required | Default                  | Description                                                  |
|------------------------|----------|--------------------------|--------------------------------------------------------------|
| `JWT_SECRET`           | **Yes**  | —                        | HS256 signing secret, ≥ 32 random bytes. `openssl rand -hex 32` |
| `CORS_ALLOWED_ORIGINS` | No       | `http://localhost:3000`  | Comma-separated list of allowed browser origins (no trailing slash) |
| `COOKIE_SECURE`        | No       | `true`                   | Set to `false` in dev (no HTTPS). Always `true` in production |
| `POSTGRES_*`           | **Yes**  | —                        | DB credentials — see `.env.example`                          |

Values that belong in `application.yml` (not env): access-token TTL (`PT15M`), BCrypt strength (`10`).

## Registration and re-authentication — `POST /api/v1/register`

This single endpoint serves two branches depending on whether `userId` is present in the body.

---

### Branch 1: First-visit registration

Creates a new anonymous identity from a password only. No email, no username.

#### Request

```
POST /api/v1/register
Content-Type: application/json

{ "password": "<plaintext, 8–64 characters>" }
```

**Password rules:** 8–64 characters inclusive (enforced by Jakarta Validation).  
`userId` must be absent or blank — this is the first-visit branch only.

#### Success response — `201 Created`

```json
{
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "accessToken": "<signed JWT>"
}
```

Plus a `Set-Cookie` header establishing the refresh session:

```
Set-Cookie: refresh_token=<opaque value>; Path=/api/v1; Max-Age=2592000; HttpOnly; SameSite=Strict
```

In production (`COOKIE_SECURE=true`) the `Secure` flag is added.

#### Error responses

All non-2xx responses follow the stable error shape:

```json
{ "code": "<STABLE_CODE>", "message": "<human text>" }
```

For validation errors, a `details` array is included:

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "details": [{ "field": "password", "message": "size must be between 8 and 64" }]
}
```

| HTTP status | `code`             | When                                                     |
|-------------|---------------------|----------------------------------------------------------|
| 400         | `VALIDATION_ERROR`  | Password missing, too short (< 8), or too long (> 64)   |

#### curl example

```bash
curl -i -X POST http://localhost:8080/api/v1/register \
  -H "Content-Type: application/json" \
  -d '{"password":"Test1234!"}'
# Expect: HTTP/1.1 201, JSON body with userId + accessToken, Set-Cookie header
```

---

### Branch 2: Returning-user re-authentication

Re-issues credentials for an existing identity. **No new user row is created.**

#### Request

```
POST /api/v1/register
Content-Type: application/json

{ "userId": "<uuid>", "password": "<plaintext, 8–64 characters>" }
```

`userId` must be a syntactically valid UUID string (the same UUID returned from first-visit registration).

#### Success response — `200 OK`

```json
{
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "accessToken": "<signed JWT>"
}
```

The response `userId` is always the same UUID as in the request — no new identity is created.

Plus a `Set-Cookie` header with a **new** refresh token (same flags as first-visit). All previously-active refresh tokens for this user are revoked before the new one is issued, preventing stale cookies from refreshing after re-entry.

#### Error responses

| HTTP status | `code`              | When                                                                     |
|-------------|----------------------|--------------------------------------------------------------------------|
| 400         | `LOGIN_FAILED`       | UUID unknown, password mismatch, or malformed UUID — same code for all   |
| 400         | `VALIDATION_ERROR`   | Password missing, too short (< 8), or too long (> 64)                   |

`LOGIN_FAILED` intentionally does not distinguish between "user not found" and "wrong password" (NFR-S6 — no information leakage). Timing is also constant: the service always performs a `BCrypt.matches` call regardless of whether the user row exists.

#### curl example

```bash
curl -i -X POST http://localhost:8080/api/v1/register \
  -H "Content-Type: application/json" \
  -d '{"userId":"550e8400-e29b-41d4-a716-446655440000","password":"Test1234!"}'
# Expect: HTTP/1.1 200, JSON body with same userId + new accessToken, new Set-Cookie header
```

## JWT access token

- **Algorithm:** HS256 (single shared secret, `JWT_SECRET` env var)
- **TTL:** 15 minutes (`app.jwt.access-token-ttl: PT15M` in `application.yml`)
- **Claims:** `sub` = userId (UUID string), `iat`, `exp`
- **Storage:** keep in memory on the client — never in `localStorage` or cookies

## Silent refresh — `POST /api/v1/refresh`

Rotates a valid refresh token and issues a new short-lived access token. Intended to be called
on PWA startup (silent refresh) so the user does not need to re-enter a password while the
refresh credential is still valid.

### Request

```
POST /api/v1/refresh
Content-Type: application/json

{}
```

The request body must be `{}` (or any valid JSON object — it is ignored). The refresh token is
read from the `refresh_token` HttpOnly cookie sent automatically by the browser.

### Success response — `200 OK`

```json
{ "accessToken": "<signed JWT>" }
```

Plus a `Set-Cookie` header with a **new** refresh token (same cookie attributes as registration).
The previous refresh token is invalidated immediately (rotation).

### Error responses

| HTTP status | `code`                   | When                                                          |
|-------------|--------------------------|---------------------------------------------------------------|
| 401         | `REFRESH_TOKEN_INVALID`  | Cookie missing, token unknown, expired, or already revoked    |

The same `REFRESH_TOKEN_INVALID` code is returned for all failure modes — no information is
leaked about whether the row existed or what hash was presented.

### Reuse / theft detection

If a **superseded or revoked** refresh token is presented, the API revokes the **entire token
family** (all tokens sharing the same `family_id`) and returns `401`. This prevents session
hijacking when a stolen token is replayed after the legitimate holder has already rotated it.

### curl cookie-jar example (local dev)

```bash
# 1. Register and save the cookie
curl -i -X POST http://localhost:8080/api/v1/register \
  -H "Content-Type: application/json" \
  -d '{"password":"Test1234!"}' \
  -c /tmp/cookies.txt

# 2. Silent refresh using saved cookie
curl -i -X POST http://localhost:8080/api/v1/refresh \
  -H "Content-Type: application/json" \
  -d '{}' \
  -b /tmp/cookies.txt \
  -c /tmp/cookies.txt
# Expect: HTTP/1.1 200, JSON with accessToken, new Set-Cookie
```

## Refresh token

- **Format:** opaque 32-byte `SecureRandom` value, Base64URL-encoded
- **Storage:** SHA-256 hash stored in `refresh_tokens.token_hash`; plaintext sent once in `Set-Cookie`, never logged
- **TTL:** 30 days (`app.refresh-token.ttl: PT720H`)
- **Rotation:** each successful call to `POST /api/v1/refresh` revokes the old token and issues a new one with the same `family_id`
- **Family revocation:** if a superseded/revoked token is replayed, all tokens in its `family_id` group are revoked

## Cookie flags

| Flag         | Dev (`COOKIE_SECURE=false`) | Prod (`COOKIE_SECURE=true`) |
|--------------|-----------------------------|-----------------------------|
| `HttpOnly`   | ✅ always                  | ✅ always                   |
| `Secure`     | ❌                         | ✅                           |
| `SameSite`   | `Strict`                   | `Strict`                    |
| `Path`       | `/api/v1`                  | `/api/v1`                   |

**SameSite policy rationale:** `Strict` is the default. It prevents the refresh cookie from being
sent on any cross-site navigation (strongest protection). `Lax` is **not** the default for this
release — if product requirements later need the cookie on safe top-level navigations (e.g. OAuth
return flows or marketing deep links), treat `Lax` as an explicit policy change and update this
README and tests together.

## Password hashing

- **Encoder:** Spring Security `DelegatingPasswordEncoder` + `BCryptPasswordEncoder`
- **Storage format:** `{bcrypt}$2a$10$…` (prefix enables forward-compatible encoder migration)
- **BCrypt strength:** `10` (`app.bcrypt.strength` in `application.yml`). Targets roughly 100–250 ms
  per hash on a prod-like CPU. Increase to 12 if tuning for a faster machine; document the chosen
  value for ops repeatability.

## ResponseEntity + ResponseCookie pattern

The registration endpoint returns status, body, and `Set-Cookie` from a single `ResponseEntity`:

```java
ResponseCookie cookie = ResponseCookie.from("refresh_token", plaintext)
    .httpOnly(true).secure(cookieSecure).sameSite("Strict")
    .path("/api/v1").maxAge(refreshTokenTtl).build();

return ResponseEntity.status(HttpStatus.CREATED)
    .header(HttpHeaders.SET_COOKIE, cookie.toString())
    .body(new RegisterResponse(result.userId(), result.accessToken()));
```

`ResponseCookie` keeps cookie attributes strongly typed; avoid raw `Set-Cookie` string concatenation.

## CORS

Configured via `SecurityConfig.corsConfigurationSource`. Allowed origins come from
`CORS_ALLOWED_ORIGINS` (default `http://localhost:3000`). Credentials are enabled —
the browser sends the `refresh_token` cookie automatically on same-origin fetch calls.
No `Access-Control-Allow-Origin: *` with credentials (browsers reject it).

## Testing

Integration tests run against the dev DB (`pagamepobre-db-1`).
No Testcontainers — tests connect to the running compose DB.

Run all tests inside the API container:

```bash
docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml test
```

## Groups — `POST /api/v1/groups`, `GET /api/v1/groups`, and `GET /api/v1/groups/{groupId}`

Requires a valid Bearer access token on all requests.

### Create a group — `POST /api/v1/groups`

Request body:

```json
{
  "name": "Viaje a Roma",
  "displayName": "Paulo"
}
```

- `name` — group display name. Trimmed before validation. Trimmed length must be 2–50 characters. Any printable Unicode is allowed (letters, digits, spaces, punctuation, accented characters, ñ, etc.).
- `displayName` — the creator's own display name within this group. Same 2–50 character constraints. Stored in `group_members`.

Responses:

| Status | Body |
|--------|------|
| `201 Created` | `{ "id": "<uuid>", "name": "<trimmed name>", "createdAt": "<ISO-8601 UTC>" }` |
| `400 Bad Request` | `{ "code": "VALIDATION_ERROR", "message": "...", "details": [{ "field": "name", "message": "..." }] }` |
| `401 Unauthorized` | `{ "code": "UNAUTHORIZED", "message": "..." }` |

The creator is automatically added to `group_members` with `status = "approved"` and the provided `displayName`.

Example:

```bash
curl -i -X POST http://localhost:8080/api/v1/groups \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Viaje a Roma","displayName":"Paulo"}'
```

### List groups — `GET /api/v1/groups`

Returns all groups where the authenticated user has an `approved` membership, ordered by `created_at DESC` (most recently created first).

Responses:

| Status | Condition |
|--------|-----------|
| `200 OK` | Array of groups: `[{ "id", "name", "createdAt" }, ...]`. An empty array `[]` is a valid success response when the user has no approved memberships. |
| `401 Unauthorized` | No valid Bearer token |

Example:

```bash
curl -i http://localhost:8080/api/v1/groups \
  -H "Authorization: Bearer <access_token>"
```

### Get group — `GET /api/v1/groups/{groupId}`

Returns group metadata for approved members.

Responses:

| Status | Condition |
|--------|-----------|
| `200 OK` | Requester is an approved member — body: `{ "id", "name", "createdAt" }` |
| `401 Unauthorized` | No valid Bearer token |
| `403 Forbidden` | Authenticated but not a member (also applies when the group ID does not exist — prevents enumeration) |
| `404 Not Found` | Requester is a member but the group no longer exists |

Example:

```bash
curl -i http://localhost:8080/api/v1/groups/<group-uuid> \
  -H "Authorization: Bearer <access_token>"
```

### Get or create invite token — `POST /api/v1/groups/{groupId}/invites`

Any approved member of a group can request its invite token. The token is generated once per group and returned idempotently on subsequent requests.

Responses:

| Status | Condition |
|--------|-----------|
| `200 OK` | Requester is an approved member — body: `{ "token": "<url-safe-base64>" }` |
| `401 Unauthorized` | No valid Bearer token |
| `403 Forbidden` | Authenticated but not an approved member (also applies when the group ID does not exist) |

The PWA constructs the full shareable invite URL using its own origin:

```
window.location.origin + '/join/' + token
```

For example: `http://localhost:5173/join/Abc123...` in dev, or `https://app.pagamepobre.com/join/Abc123...` in prod.

Example:

```bash
curl -i -X POST http://localhost:8080/api/v1/groups/<group-uuid>/invites \
  -H "Authorization: Bearer <access_token>"
```

## Invite entry path — `GET /api/v1/invites/{token}` and `POST /api/v1/invites/{token}/join`

Requires a valid Bearer access token on all requests.

### Preview group from invite token — `GET /api/v1/invites/{token}`

Returns minimal group metadata so the PWA can show a preview before the user decides to join.

Responses:

| Status | Condition |
|--------|-----------|
| `200 OK` | Token exists — body: `{ "groupId": "<uuid>", "groupName": "<string>" }` |
| `401 Unauthorized` | No valid Bearer token |
| `404 Not Found` | Token does not exist (no group information is revealed) |

Example:

```bash
curl -i http://localhost:8080/api/v1/invites/<invite-token> \
  -H "Authorization: Bearer <access_token>"
```

### Request membership — `POST /api/v1/invites/{token}/join`

Submits a join request with a display name. The creator (or future admin) must approve pending requests before the user becomes an approved member.

Request body:

```json
{ "displayName": "Ana" }
```

- `displayName` — the requester's desired display name within this group. Trimmed before validation. Trimmed length must be 2–50 characters. Any printable Unicode is allowed.

Responses:

| Status | Condition |
|--------|-----------|
| `201 Created` | New pending membership created — body: `{ "status": "pending" }` |
| `200 OK` | User already has a pending membership (idempotent) — body: `{ "status": "pending" }` |
| `400 Bad Request` | `{ "code": "VALIDATION_ERROR", "message": "...", "details": [{ "field": "displayName", "message": "..." }] }` |
| `401 Unauthorized` | No valid Bearer token |
| `404 Not Found` | Invite token does not exist |
| `409 Conflict` | `{ "code": "ALREADY_MEMBER", "message": "..." }` — user is already an approved member |
| `409 Conflict` | `{ "code": "DISPLAY_NAME_TAKEN", "message": "..." }` — display name (case-insensitive) is already in use by another member (pending or approved) |

Example:

```bash
curl -i -X POST http://localhost:8080/api/v1/invites/<invite-token>/join \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -d '{"displayName":"Ana"}'
```

## Pending membership management — `GET /api/v1/groups/{groupId}/members/pending`, `POST /api/v1/groups/{groupId}/members/{memberId}/approve`, `DELETE /api/v1/groups/{groupId}/members/{memberId}`

Requires a valid Bearer access token on all requests. Any **approved** group member can list, approve, or decline pending members.

### List pending members — `GET /api/v1/groups/{groupId}/members/pending`

Returns all pending membership requests for the group, ordered by `joined_at ASC` (oldest first).

Responses:

| Status | Condition |
|--------|-----------|
| `200 OK` | Requester is an approved member — body: `{ "members": [{ "id": "<uuid>", "displayName": "<string>", "requestedAt": "<ISO-8601 UTC>" }, ...] }`. An empty array `members: []` is valid when there are no pending requests. |
| `401 Unauthorized` | No valid Bearer token |
| `403 Forbidden` | Authenticated but not an approved member (pending-status users and non-members are both excluded) |
| `404 Not Found` | Group does not exist |

Example:

```bash
curl -i http://localhost:8080/api/v1/groups/<group-uuid>/members/pending \
  -H "Authorization: Bearer <access_token>"
```

### Approve a pending member — `POST /api/v1/groups/{groupId}/members/{memberId}/approve`

Approves a pending membership request. `memberId` is the `group_members.id` UUID. No request body.

Responses:

| Status | Condition |
|--------|-----------|
| `200 OK` | Member approved (or was already approved — idempotent) — body: `{ "status": "approved" }` |
| `401 Unauthorized` | No valid Bearer token |
| `403 Forbidden` | Authenticated but not an approved member |
| `404 Not Found` | Group does not exist, or member does not exist in this group |

Example:

```bash
curl -i -X POST http://localhost:8080/api/v1/groups/<group-uuid>/members/<member-uuid>/approve \
  -H "Authorization: Bearer <access_token>"
```

### Decline a pending member — `DELETE /api/v1/groups/{groupId}/members/{memberId}`

Declines (removes) a pending membership request. `memberId` is the `group_members.id` UUID. Cannot be used to remove already-approved members.

Responses:

| Status | Condition |
|--------|-----------|
| `204 No Content` | Pending member row removed |
| `401 Unauthorized` | No valid Bearer token |
| `403 Forbidden` | Authenticated but not an approved member |
| `404 Not Found` | Group does not exist, or member does not exist in this group, or member is already approved |

Example:

```bash
curl -i -X DELETE http://localhost:8080/api/v1/groups/<group-uuid>/members/<member-uuid> \
  -H "Authorization: Bearer <access_token>"
```

## Expenses — `POST /api/v1/groups/{groupId}/expenses` and `GET /api/v1/groups/{groupId}/expenses`

Requires a valid Bearer access token on all requests. The authenticated user must be an **approved member** of the group.

The `payerId` in the request body identifies who paid the expense. It may be different from the authenticated user — this supports recording expenses on behalf of other members.

### Request

```
POST /api/v1/groups/{groupId}/expenses
Content-Type: application/json
Idempotency-Key: <client-generated-uuid>

{
  "payerId": "<uuid of payer — any approved group member>",
  "amountCents": 10000,
  "description": "Cena viernes",
  "participantIds": ["<uuid1>", "<uuid2>", "<uuid3>"]
}
```

- `payerId` — UUID of the member who paid. Must be an approved group member.
- `amountCents` — positive integer. All currency is stored as integer cents (100.00 € = 10000).
- `description` — 1–200 characters after trimming.
- `participantIds` — array of UUID strings. Must contain at least 2 unique IDs (the payer plus at least one other person). If the payer is omitted, they are auto-added by the service.
- `Idempotency-Key` header — **required**. A client-generated UUID that uniquely identifies this expense. Replays with the same key return the original expense (same `201` status and body) without creating a duplicate. Keys are permanently consumed and never expire.

### Equal-split computation model

The expense amount is divided equally among all participants using integer arithmetic:

- `share = amountCents / participantCount` (integer division, floor)
- `remainder = amountCents - (share * participantCount)`
- The payer is credited the full `amountCents`
- Each participant owes `share`, plus 1 extra cent for the first `remainder` participants when sorted by UUID (deterministic ordering)

The balance snapshot is recomputed from **all** existing expenses for the group inside the same transaction.

### Success response — `201 Created`

```json
{
  "id": "<uuid>",
  "groupId": "<uuid>",
  "amountCents": 10000,
  "description": "Cena viernes",
  "payerId": "<uuid>",
  "participantIds": ["<uuid1>", "<uuid2>", "<uuid3>"],
  "idempotencyKey": "<uuid>",
  "createdAt": "<ISO-8601 UTC>",
  "updatedAt": null
}
```

### Error responses

| HTTP status | `code` | When |
|-------------|--------|------|
| `400 Bad Request` | `VALIDATION_ERROR` | `amountCents` missing, zero, or negative; `description` blank or > 200 chars; `payerId` blank or invalid UUID; `participantIds` empty or < 2 unique IDs; any ID not an approved member; missing `Idempotency-Key` header |
| `401 Unauthorized` | `UNAUTHORIZED` | Missing or invalid Bearer token |
| `403 Forbidden` | `FORBIDDEN` | Authenticated user is not an approved member (also returned for non-existent groups — prevents enumeration) |
| `404 Not Found` | `NOT_FOUND` | Requester is a member but the group no longer exists |

Example:

```bash
curl -i -X POST http://localhost:8080/api/v1/groups/<group-uuid>/expenses \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"payerId":"<payer-uuid>","amountCents":10000,"description":"Cena viernes","participantIds":["<uuid1>","<uuid2>","<uuid3>"]}'
```

### List expenses — `GET /api/v1/groups/{groupId}/expenses`

Returns a cursor-paginated list of expenses for the group, ordered by `created_at DESC` (newest first).

Requires a valid Bearer access token. The authenticated user must be an **approved member** of the group.

#### Query parameters

| Param       | Type    | Default | Description                                                        |
|-------------|---------|---------|--------------------------------------------------------------------|
| `pageSize`  | integer | 20      | Number of items per page. Clamped to 1–50. Non-integer defaults to 20. |
| `cursor`    | string  | —       | Opaque string from a previous `nextCursor`. Omit for the first page. |

#### Success response — `200 OK`

```json
{
  "items": [
    {
      "id": "<uuid>",
      "groupId": "<uuid>",
      "payerId": "<uuid>",
      "payerDisplayName": "Paulo",
      "amountCents": 10000,
      "description": "Cena viernes",
      "participantIds": ["<uuid1>", "<uuid2>", "<uuid3>"],
      "createdAt": "<ISO-8601 UTC>",
      "updatedAt": "<ISO-8601 UTC or null>"
    }
  ],
  "nextCursor": "<opaque-string-or-null>"
}
```

- `payerDisplayName` — the payer's display name from `group_members`. `null` if the payer has no membership row for this group.
- `participantIds` — UUID strings of all participants for each expense.
- `updatedAt` — ISO-8601 UTC timestamp if the expense has been edited, or `null` if never edited.
- `nextCursor` — opaque string to fetch the next page. `null` when there are no more items.

#### Error responses

| HTTP status | `code` | When |
|-------------|--------|------|
| `401 Unauthorized` | `UNAUTHORIZED` | Missing or invalid Bearer token |
| `403 Forbidden` | `FORBIDDEN` | Authenticated user is not an approved group member (also returned for non-existent groups to prevent enumeration) |

#### Example — first page

```bash
curl -i "http://localhost:8080/api/v1/groups/<group-uuid>/expenses?pageSize=10" \
  -H "Authorization: Bearer <access_token>"
```

#### Example — next page

```bash
curl -i "http://localhost:8080/api/v1/groups/<group-uuid>/expenses?cursor=<nextCursor>" \
  -H "Authorization: Bearer <access_token>"
```

### Edit expense — `PUT /api/v1/groups/{groupId}/expenses/{expenseId}`

Allows any approved group member to update an existing expense's amount, description, payer, and participants. The balance snapshot is recomputed from all expenses inside the same transaction.

Requires a valid Bearer access token. The authenticated user must be an **approved member** of the group. There is no creator restriction — all approved members have equal rights to edit any expense.

#### Request

```
PUT /api/v1/groups/{groupId}/expenses/{expenseId}
Content-Type: application/json

{
  "payerId": "<uuid of payer — any approved group member>",
  "amountCents": 5000,
  "description": "Updated cena",
  "participantIds": ["<uuid1>", "<uuid2>"]
}
```

- `payerId` — UUID of the member who paid. Must be an approved group member.
- `amountCents` — positive integer.
- `description` — 1–200 characters after trimming.
- `participantIds` — array of UUID strings. Must contain at least 2 unique IDs. If the payer is omitted, they are auto-added by the service.

#### Success response — `200 OK`

```json
{
  "id": "<uuid>",
  "groupId": "<uuid>",
  "amountCents": 5000,
  "description": "Updated cena",
  "payerId": "<uuid>",
  "participantIds": ["<uuid1>", "<uuid2>"],
  "createdAt": "<ISO-8601 UTC>",
  "updatedAt": "<ISO-8601 UTC>"
}
```

- `updatedAt` — always a non-null ISO-8601 UTC timestamp set to the moment of the latest update.

#### Error responses

| HTTP status | `code` | When |
|-------------|--------|------|
| `400 Bad Request` | `VALIDATION_ERROR` | `amountCents` zero or negative; `description` blank or > 200 chars; `payerId` invalid UUID or not an approved member; `participantIds` invalid UUID, < 2 unique IDs, or not all approved members |
| `401 Unauthorized` | `UNAUTHORIZED` | Missing or invalid Bearer token |
| `403 Forbidden` | `FORBIDDEN` | Authenticated user is not an approved group member |
| `404 Not Found` | `NOT_FOUND` | No expense with the given `expenseId` exists in the group (checked after membership) |

#### Example

```bash
curl -i -X PUT http://localhost:8080/api/v1/groups/<group-uuid>/expenses/<expense-uuid> \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -d '{"payerId":"<payer-uuid>","amountCents":5000,"description":"Updated cena","participantIds":["<uuid1>","<uuid2>"]}'
```

## API versioning

All routes are prefixed `/api/v1`. Future breaking changes will use `/api/v2`.
