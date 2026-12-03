# Share Meal Java API

Java replacement for the Express API. All 19 operations are implemented under the existing `/api` paths. Express/Vercel remains deployed and available for rollback; no traffic or frontend configuration was changed.

## Local setup on Windows

Install a Java **21 JDK**, set `JAVA_HOME` to that JDK, and add its `bin` directory to `PATH`. Maven need not be installed: the official Maven Wrapper 3.3.4 downloads Maven 3.9.11. First build needs internet access. The build enforces Java 21.

From this directory in PowerShell:

```powershell
java -version
.\mvnw.cmd -B verify
```

Linux/macOS: `chmod +x mvnw && ./mvnw -B verify`.

Set `SUPABASE_URL` and `SUPABASE_SERVICE_KEY` in the process environment using your existing secret-management method. `.env.example` lists names only; Spring does **not** automatically load `.env`. Do not put service credentials in command arguments, Git, application YAML or the frontend. For local testing use a separate Supabase project whose schema already matches the audited database. No schema setup runs on startup.

```powershell
$env:PORT = '3000'
$env:SPRING_PROFILES_ACTIVE = 'dev'
java -jar target/application.jar
```

Alternatively: `.\mvnw.cmd spring-boot:run`. When Express also runs locally, give Java another port. Dev Swagger UI: `http://localhost:3000/swagger-ui/index.html`; OpenAPI: `/v3/api-docs`. Production and default profiles disable both. `/api/health` is public; all domain operations require a Supabase access token.

## Configuration

| Variable | Required | Purpose |
| --- | --- | --- |
| `SUPABASE_URL` | Yes | Existing Supabase HTTPS origin, no path, query or credentials; loopback HTTP permitted for isolated tests/local Supabase |
| `SUPABASE_SERVICE_KEY` | Yes | Privileged server credential, never a frontend key |
| `PORT` | No | HTTP port, default 3000; Docker 8080; supplied EB config 5000 |
| `SPRING_PROFILES_ACTIVE` | No | `dev` enables docs; `prod` enables proxy-header handling and keeps docs disabled |

Startup validation rejects missing settings and unsafe Supabase origins. URL and credential configuration are not exposed by Actuator. Inject environment from the hosting platform's secret store. Never enable HTTP wire/header logging in production.

## Implemented architecture

Spring Boot 4.2.0, Java 21, MVC, Security, Bean Validation, Jackson 3, RestClient, Actuator, springdoc 3.2.1 and Maven. Versions were checked against the [official Spring system requirements](https://docs.spring.io/spring-boot/system-requirements.html), [springdoc compatibility documentation](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot), and Maven Central on 2026-12-04. Spring Boot 4.2 supports Java 21; springdoc 3.2.1 targets Boot 4.2.

Modules under `com.sharemeal`:

- `config`: validated settings, security/CORS, HTTP body limit/correlation, health and OpenAPI.
- `security`: stateless remote bearer verification, verified actor and DB application role.
- `account`, `donation`, `request`, `pickup`: controllers, input/output DTOs and services.
- `notification`: inbox cursor/read services and bounded activity-driven push delivery.
- `integration.supabase`: fixed-origin privileged PostgREST and separate Auth HTTP clients.
- `integration.expo`: fixed Expo endpoint with an eight-second timeout and no Supabase headers.
- `common.validation`, `common.exception`: compatibility validation and JSON error handling.

DTO request fields deliberately retain JSON values until validation: numeric strings, missing versus null, and legacy error messages must survive migration. Bean Validation validates configuration; domain validation mirrors Express rather than introducing stricter coercion. Raw Supabase rows remain JSON trees inside named response wrappers, preserving geography encoding, nullable columns, nested joins and numeric representations. No Hibernate/JPA/JDBC or schema-management dependency is present.

Every authenticated request calls Supabase `/auth/v1/user` with the user's bearer token, then queries `app_users.role` with the service credential. Missing/rejected identity is 401, verification/profile availability failure 503. A verified unregistered identity remains permitted to register; `/api/auth/me` returns the existing 404. Client metadata, JWT platform role, request actor IDs and navigation never determine authorization.

PostgREST queries retain explicit ownership filters and relational projections. `register_food_profile`, `create_food_donation`, `change_food_workflow`, `expire_old_donations` and `get_nearby_donations` remain responsible for existing transactions and PostGIS work. The Java API does not run migrations or reproduce SQL transitions. All seven tables, triggers, RLS/grants, Auth and Storage stay in Supabase. No new `get_nearby_ngos` runtime call or realtime subscription was added.

Inbox notifications still originate inside SQL transactions. Push delivery follows successful operations or inbox reads: recover scoped stale claims after five minutes, select up to 100 eligible records below three attempts, claim by status/attempt count, skip invalid tokens, persist Expo tickets/errors, and clear rejected tokens only if unchanged. Failures are isolated from successful domain responses. No scheduler, queue or worker was introduced. Expo ticket acceptance is not a device delivery receipt; retries remain activity-driven and duplicate external delivery after process interruption remains possible.

## Health and logging

- `GET /api/health`: unchanged `{ "status": "ok", "timestamp": "...Z" }`, independent of database availability.
- `GET /actuator/health/liveness`: process availability.
- `GET /actuator/health/readiness`: PostgREST application-table access and Supabase Auth health. Uses `select=id&limit=0`, never expires or mutates food.
- Actuator exposes only health, with no components/details. A readiness failure returns 503.

Structured JSON console logs contain method/status/duration and MDC `requestId`. `X-Request-ID` accepts only bounded safe characters; otherwise a UUID is generated. Logs omit tokens, request bodies, query strings, user emails, configuration values and downstream exception messages. Outbound connections never follow redirects; the privileged gateway accepts only internal relative table/RPC paths. Separate Expo client cannot inherit Supabase credentials.

## Tests and delivery

Run `.\mvnw.cmd -B verify` to compile, execute all Java tests and produce executable `target/application.jar`. No real Supabase credentials are required. JUnit Jupiter **5.14.1** is pinned as requested. Because Spring Framework 7.1's `SpringExtension` requires JUnit 6, tests use ordinary JUnit 5 lifecycle hooks to start Spring contexts and configure MockMvc; they do not use that incompatible extension. Mockito, MockMvc, real loopback HTTP, a local Supabase HTTP double and mocked Expo transport are used.

The HTTP test optionally runs the existing frontend TypeScript API transport/wrappers unchanged via Node and installed frontend dependencies. It checks the Axios interceptor, 15-second timeout, wrappers, bodyless operations, envelopes and error conversion. It does not run Expo, maps, Storage or a device. Docker's Java-only build skips this one optional frontend check because frontend files/dependencies are outside its build context.

See [API_COMPATIBILITY.md](API_COMPATIBILITY.md) for the endpoint matrix, test evidence and opt-in isolated Supabase concurrency runner. Existing `backend/tests/` remain intact. From the repository root:

```powershell
npm --prefix backend test
npm --prefix share-meal run lint
npm --prefix share-meal run typecheck
```

See [DEPLOYMENT.md](DEPLOYMENT.md) for Docker, Elastic Beanstalk, HTTPS cutover and rollback. Keep `EXPO_PUBLIC_API_URL` unchanged until deployment verification and owner-authorized cutover. Its value is the HTTPS **host root**, without `/api`; existing wrappers add `/api`.
