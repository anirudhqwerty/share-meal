# API compatibility and acceptance matrix

Source contract: `backend/api/index.js`, `middleware/auth.js`, all five `routes/*.js`, `lib/validation.js`, `lib/expiry.js`, `lib/push-notifications.js`, and root `ARCHITECTURE.md` sections 3–4. This migration keeps their public fields and SQL business boundaries. Tables/functions/grants/triggers are unchanged.

## All 19 operations

All domain routes require `Authorization: Bearer <Supabase access token>`. Errors use `{"error":"message"}`. Public health is independent of dependencies.

| Method | Path | Request / authorization | Success |
| --- | --- | --- | --- |
| GET | `/api/health` | Public | 200 `{status,timestamp}` |
| POST | `/api/auth/register` | Verified identity; `role`, optional `phone`, `organizationData`; immutable registered role | 200 `{success,userId,role}` |
| GET | `/api/auth/me` | Verified identity; 404 means unregistered | 200 `{user,profile,registrationComplete}` |
| PATCH | `/api/auth/preferences` | NGO; numeric whole `notification_radius_km` 1–100 | 200 `{profile}` |
| PATCH | `/api/auth/push-token` | Own account; `expo_push_token` valid Expo string/null/empty | 200 `{success}` |
| POST | `/api/donations` | Donor; `food_type,quantity,latitude,longitude,expiry_time`; optional `address,image_path` | 201 `{donation}` |
| GET | `/api/donations` | Donor own rows; NGO `lat,lng,radius?` (default 5, range >0 to 100) | 200 `{donations}` |
| GET | `/api/donations/{id}` | Donor owner; NGO available/pending or own historical request | 200 `{donation,requests}` |
| PATCH | `/api/donations/{id}/expire` | Owning donor; body optional | 200 RPC `{success}` |
| POST | `/api/requests` | NGO; `donation_id` | 201 `{request}` |
| GET | `/api/requests/mine` | NGO own requests | 200 `{requests}` |
| PATCH | `/api/requests/{id}/approve` | Owning donor; optional `scheduled_time` | 200 `{success,pickup}` |
| PATCH | `/api/requests/{id}/reject` | Owning donor; body optional; supplied schedule still validated | 200 `{success}` |
| GET | `/api/pickups` | Donor/NGO relational ownership scope | 200 `{pickups}` |
| PATCH | `/api/pickups/{id}/complete` | Either owning participant; body optional | 200 `{success,pickup,donation_id}` |
| PATCH | `/api/pickups/{id}/cancel` | Either owning participant; body optional | 200 `{success,pickup,donation_id}` |
| GET | `/api/notifications` | Own inbox; optional `cursor` | 200 `{notifications,nextCursor}` |
| PATCH | `/api/notifications/{id}/read` | Own notification; body optional | 200 `{success}` |
| PATCH | `/api/notifications/read-all` | Own unread inbox; body optional | 200 `{success}` |

`ApiCompatibilityTest.allNineteenOperations` exercises every matrix row. Domain response records wrap raw PostgREST JSON without remapping columns or geography. Snake_case, camelCase exceptions, nullable values, relational objects/arrays and numeric/string coordinates survive. Generated OpenAPI is verified to contain 19 operations and request DTO fields. Actuator and development docs are operational endpoints, separate from this catalogue.

## Validation and authorization

- Strict case-insensitive Bearer syntax; remote Supabase Auth UUID/email verification; DB role lookup. Identity rejection 401; verification or role lookup outage 503; business role/ownership rejection 403. Unregistered users remain authenticated. Actor IDs are never accepted from a payload.
- Registration retains address/map checks, donor/NGO text limits, phone ≤20, default NGO radius 5 and numeric-string coordinate/radius acceptance. Radius preferences deliberately require a JSON number, matching Express. Profiles cannot switch registered roles.
- Food type ≤500 and quantity ≤100 trimmed, coordinates ±90/±180, optional address ≤2000, truthy HTTP(S) image URL ≤2048, future parseable expiry. No new UI 168-hour cap, radius-based detail gate or stricter completion expiry rule.
- UUID format checked before domain queries. Empty mutation bodies work. Malformed JSON, non-object bodies and oversized JSON receive 400/413; application body limit is 10 MiB including chunked requests. Unknown paths/methods use JSON 404. CORS remains permissive without cookies, matching Express's native/web bearer API.
- `P0002→404`, `42501→403`, `23505/23514→409`, `22023→400`; other workflow failures use generic 500. Create/query/profile handlers preserve their route-specific status/messages rather than globally normalizing SQL errors.
- HTTP instants are UTC milliseconds when Java generates them. Database response timestamps remain unchanged. Cursor timestamp strings retain up to six fractional digits and their original offsets; URI variables encode `+` safely.

## Query and workflow coverage

Donation list/detail and NGO request history retain lazy `expire_old_donations` calls. Nearby search invokes real `get_nearby_donations` with coordinates/radius; Java only retains the existing additional expiry-result filter. PostGIS continues meter-based geography filtering and kilometer distance/order. Direct detail/request eligibility remains independent of discovery radius.

Queries preserve `donors(...)`, donor-only `ngos(...)`, `pickups(*)`, nested food organizations and `!inner` ownership filters. Request/create/approval/rejection/expiry/completion/cancellation use the same restricted RPCs and verified user. Database locks, rollback, competing request rejection, cancellation reopening and notification triggers remain in those existing functions.

Notification projection is exactly `id,title,message,is_read,created_at,donation_id,request_id`. It excludes delivery tokens/attempts/errors/tickets. Sort is `created_at.desc,id.desc`, limit 50; base64url JSON cursor contains `id,created_at`. A full page yields a cursor even if the following page is empty. Read/read-all always filter user ownership.

Push tests cover payload routing/channel/sound/IDs, invalid-token skip, tickets and errors, retry exhaustion, scoped stale recovery, failed claims, 100-item limit, competing claims and conditional token cleanup. The competing-claim Java unit test uses a synchronized in-memory HTTP-gateway double; it is **not** evidence of real PostgreSQL concurrency.

## Automated checks

Implementation verification on 2026-12-04: **97 Java tests passed** (zero failures/errors/skips), all **29** existing Node regressions passed, frontend lint/typecheck passed, executable JAR built, and Windows EB ZIP layout verified. Counts include mocked/isolated HTTP checks and are not live Supabase integration results.

```powershell
# backend-java/
.\mvnw.cmd -B verify
# repository root
npm --prefix backend test
npm --prefix share-meal run lint
npm --prefix share-meal run typecheck
```

Java suites:

| Suite | What it proves |
| --- | --- |
| `ApiCompatibilityTest` | All endpoint routes, auth distinctions, unregistered/immutable roles, validation/status/envelopes, verified actor, ownership filters/projections, cursor precision, CORS, liveness/privacy |
| `SupabaseHttpTest` | Real RestClient against local HTTP server: identity/service header separation, encoded nested projections/offsets, representation handling, SQLSTATE parsing, redirect/host isolation |
| `PushDeliveryTest` | Delivery state behavior against a stateful gateway double and mocked Expo; includes two concurrent Java delivery calls |
| `ExpoHttpTest` | Expo fixed HTTP endpoint, JSON headers, no Supabase credentials, ticket parsing and HTTP error persistence input |
| `HttpApiIntegrationTest` | Actual embedded Java HTTP server and local Supabase HTTP double; readiness outage, public health, Swagger, chunked size limit and actual existing frontend transport/wrappers |
| `ConfigurationTest` | Jakarta startup validation and safe configuration string representation |

Existing Node regressions remain unchanged: 8 mocked API tests, 6 mocked push tests, 15 isolated PGlite workflow/trigger/rollback/permission tests. PGlite tests load existing SQL only into their disposable in-memory database. Their POINT/PostGIS shim does not prove real geography or multi-connection locking.

Frontend wrapper execution reads/transpiles existing `share-meal/services/*.ts` without editing them, retains actual Axios transport/interceptors, and supplies an isolated session provider/API base. It is an HTTP contract check, not Expo UI, real Auth sessions, Storage upload or device verification.

## Optional real Supabase/PostGIS/concurrency verification

The runner is implemented in `tests/isolated-supabase.cjs`. It starts the built Java JAR locally with **only explicit test-project settings**, creates temporary test accounts, tests every REST operation plus simultaneous approval transactions, verifies PostGIS nearby filtering, competitor rejection, ownership, completion/cancel/reopen and inbox behavior, then removes only its created accounts/data. It does not apply SQL or create/reset a database.

Use an already-prepared **dedicated disposable Supabase test project** with the audited tables/functions/triggers/grants, no real users and no real push tokens. Supply its credentials through a trusted secret method. Do not reuse production fixtures or production service credentials. The runner requires matching project reference and refuses URLs found in existing frontend/backend env files. Its safety checks complement, but cannot establish ownership of, the project you choose.

```powershell
# Build first. Set TEST_SUPABASE_URL and TEST_SUPABASE_SERVICE_KEY securely.
$env:SHAREMEAL_RUN_ISOLATED_TESTS = 'yes'
$env:SHAREMEAL_TEST_PROJECT_REF = '<dedicated-test-project-reference>'
node tests/isolated-supabase.cjs
```

The separate test project must use different Supabase configuration from the deployed app. No test credentials were provided and this runner was **not executed** during implementation. Transaction rollback tests currently run through retained PGlite SQL tests; true Supabase/PostGIS/concurrency results are not claimed.

## Remaining deployment acceptance checks

Real Supabase round trips and concurrent SQL workflow verification; Docker build/runtime; EB/cloud deployment, TLS and ingress behavior; real mobile/web sessions and Storage/maps; actual Expo/FCM device delivery/receipts; latency/load/cold-start behavior; live schema drift and grants. An additional standalone packaged-JAR smoke launch was rejected by automatic approval review with `blocked by policy`; the JAR was built and embedded-server HTTP tests passed, but that separate process smoke test was not performed. Express remains the deployed implementation until these gates and explicit cutover authorization are satisfied. No deployment/device/live-integration claim follows from mocked tests.
