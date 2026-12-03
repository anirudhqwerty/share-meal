# Share Meal technical architecture

Analysis date: 2026-12-04. Source baseline: `dc78f13` on `fix/full-app-audit`.

## 1. Scope, evidence, and current operational state

This report originally documented the Express application and assessed a future Java Spring Boot migration. Sections 1–8 preserve that audit and proposal history. **Section 9 records the subsequently implemented Java replacement in `backend-java/`, its verification and deployment limits.** Express remains deployed; no production traffic or frontend API configuration has been changed.

**Current state:** the backend is deployed, the database is hosted in Supabase and connected, and the React Native application is working. These operational facts were confirmed by the repository owner during this review. Independently, a read-only request to `https://share-meal-six.vercel.app/api/health` returned HTTP 200 and `{"status":"ok","timestamp":"2026-12-03T19:32:28.005Z"}`. The health route itself does not query the database; database connectivity and app operation are owner-confirmed, rather than conclusions derived from that route.

Evidence labels used throughout:

- **Source-verified:** behavior or configuration found in the current checkout. Unless qualified otherwise, descriptions of implementation below have this meaning.
- **Owner-confirmed:** current external operational state supplied by the owner.
- **Recorded:** historical verification/deployment claims in repository documentation.
- **Unverified detail:** a particular external setting or live catalog definition was not independently inspected during this documentation task. This does not mean the application is broken or disconnected.
- **Proposed:** recommendations for a future migration, not current implementation.

The requested `dweller` directory is entirely excluded. The checkout contains a similarly named `dwellr` directory; it was also entirely excluded. Neither directory's contents were searched, read, or used for this report.

Review covered project-owned frontend/backend source, SQL, configuration, dependency manifests and lockfiles, tests, development scripts, root documentation, and local requirements documents. Generated exports, APK, screenshots, caches, and browser logs were inventoried or checked through metadata/representative files; bundled dependencies and binary assets were not decompiled or treated as independent source. Environment files were checked for variable names only. No secret values appear here. Git internals were used only for branch/status/history information. No `.codegraph/` index existed at the root or either application root; source was inspected directly. The owner's later authorization to initialize CodeGraph was optional and initialization was unnecessary.

No dependencies were installed, application servers started, migration scripts executed, database changes made, or existing source files edited. The only remote application request made for this review was the public health check. No live fixture tools were executed.

### 1.1 Repository inventory

| Path | Responsibility |
| --- | --- |
| `share-meal/app/` | Expo Router screens and navigation layouts |
| `share-meal/components/` | Domain cards, pickup actions, location maps, UI primitives, skeletons, template helpers |
| `share-meal/context/AuthContext.tsx` | Account/session bootstrap, profile cache, registration state, push registration |
| `share-meal/services/` | Axios transport and domain API wrappers; Auth and Storage SDK calls |
| `share-meal/lib/` | Lazy Supabase client; platform-gated notification module |
| `share-meal/hooks/`, `utils/`, `constants/` | Location/time/theme helpers, geo validation, alerts, config and visual tokens |
| `share-meal/schema.sql`, `share-meal/migrations/` | Initial schema and migrations 001–005 |
| `share-meal/assets/images/` | Brand, app/splash icons and retained Expo template imagery |
| `share-meal/app.json`, `app.config.js`, `eas.json` | Expo/native configuration and EAS build profiles |
| `share-meal/package.json`, `package-lock.json` | Frontend scripts, dependencies and resolved dependency tree |
| `share-meal/tsconfig.json`, `eslint.config.js`, `.vscode/` | Strict TypeScript, lint and editor configuration |
| `share-meal/scripts/` | Project reset helper and legacy safe-area source rewrite helper; neither is runtime logic |
| `backend/api/index.js` | Express entry point, middleware, route mounting, health/errors |
| `backend/routes/` | Auth/profile, donations, requests, pickups and notifications HTTP handlers |
| `backend/middleware/auth.js` | Supabase token verification and application-role lookup |
| `backend/lib/` | Environment loading, server Supabase client, validation, expiry and push delivery |
| `backend/scripts/` | Historical SQL migration and controlled Supabase migration runner |
| `backend/tests/` | Mocked API/push regressions, PGlite workflow tests, explicit live integration tools |
| `backend/vercel.json`, `.vercelignore`, `.vercel/` | Vercel routing/build configuration and local project link |
| `DESIGN.md` | Existing product visual identity and interaction constraints |
| `VERIFICATION.md` | Historical audit, tests, deployment and outstanding device checks |
| `PROJECT_CONTEXT.md` | Local project brief; corroborating context, not a substitute for source |
| Root DOCX documents and `SRS DOCUMENT FORMAT.pdf` | Requirements/history and an external SRS format example; not executable architecture |
| `output/web-audit/`, `output/release-check/`, `output/android-audit/` | Generated static web and native JS/assets exports |
| `output/android-fcm/share-meal-preview.apk` | Local Android APK artifact; ZIP contains Android manifest, but was not installed in this review |
| `output/verification/`, `output/pdf/` | Prior screenshots and generated requirements PDF |
| Root/app `.expo/`, `.playwright-mcp/` | Machine-local Expo state and prior browser automation logs |
| Root/app/backend ignore files | Git, EAS and Vercel packaging exclusions |

There is no root application package/workspace manifest. Frontend and backend are separate npm projects with lockfile version 3. No checked-in Java project, Dockerfile, Kubernetes/Terraform setup, or CI workflow was found within the included scope.

### 1.2 Documentation conflicts

Implementation takes precedence over older prose:

- `backend/routes/auth.js` still has an OTP-related comment, but `share-meal/services/auth.service.ts` and `app/(auth)/login.tsx` implement **email/password**, not an OTP screen or OTP endpoint.
- Root `Food Redistribuition System.docx`, its two dated backups, and `output/pdf/Food Redistribuition System - SRS Preview.pdf` contain older or mixed claims about admin users, absent push delivery, incomplete lifecycle/RLS, localhost defaults and meal-impact totals. Current source implements two roles, transactional lifecycle operations, restricted business access and push delivery attempts; there is no admin implementation or meals-saved model.
- `VERIFICATION.md` records FCM credentials/build setup as remaining work; `share-meal/README.md` and the later source baseline record configured EAS FCM credentials. A local APK also exists. None alone establishes a particular signed store release or delivery receipt.
- README language such as “real-time map” describes discovery UX. There are no Supabase Realtime subscriptions in application source.
- `SRS DOCUMENT FORMAT.pdf` is an “Amazing Lunch Indicator” specification/template, not a Share Meal infrastructure definition.

## 2. Frontend architecture

### 2.1 Framework and dependencies

The client is a TypeScript React Native application built with Expo, targeting Android, iOS and web. `share-meal/package.json` points `main` to `expo-router/entry`. Native projects are generated rather than checked in; `app.json` enables the React Native New Architecture. Web output is static. Typed routes and React Compiler are enabled as Expo experiments.

| Dependency area | Declared versions / purpose |
| --- | --- |
| Core | Expo `~54.0.33`, React/React DOM `19.1.0`, React Native `0.81.5`, React Native Web `~0.21.0` |
| Navigation | Expo Router `~6.0.23`; React Navigation native `^7.1.8`, bottom-tabs `^7.21.0`, elements `^2.6.3` |
| Data/identity | Supabase JS `^2.105.1`; Axios `^1.15.2`; AsyncStorage `2.2.0` |
| Maps/location | react-native-maps `1.20.1`; Leaflet `^1.9.4`; expo-location `~19.0.8` |
| Media/push | expo-image-picker `~17.0.11`; expo-notifications `~0.32.17`; expo-image `~3.0.11` |
| Native interaction | gesture-handler `~2.28.0`, screens `~4.16.0`, safe-area-context `~5.6.0`, Reanimated `~4.1.1`, worklets `0.5.1`, haptics `~15.0.8` |
| Expo support | constants `~18.0.13`, dev-client `~6.0.21`, splash-screen `~31.0.13`, status-bar `~3.0.9`, system-ui `~6.0.9`, font `~14.0.11` |
| Additional UI/platform packages | vector-icons `^15.0.3`, blur `~15.0.8`, linear-gradient `~15.0.8`, linking `~8.0.11`, web-browser `~15.0.10`, symbols `~1.0.8`, datetimepicker `8.4.4` |
| Development | TypeScript `~5.9.2`, ESLint `^9.25.0`, eslint-config-expo `~10.0.0`, React/Leaflet type packages; PostCSS override `^8.5.33` |

Declared ranges are not exact installed versions. The lockfile resolves Expo **54.0.38**, Expo Router **6.0.24**, Axios **1.20.0**, TypeScript **5.9.3**, Supabase JS **2.105.1**, React **19.1.0**, and React Native **0.81.5**. Dependency presence does not imply use by a current business screen; for example, approval currently does not expose a date-time picker.

### 2.2 Navigation and screens

`share-meal/app/_layout.tsx` composes `GestureHandlerRootView`, `SafeAreaProvider`, fixed dark status-bar content, configuration checks, `AuthProvider`, `AuthGuard`, and a headerless root stack. Auth screens use a nested stack; each role uses a tab navigator with hidden detail destinations. Group names are Expo Router organization, not backend route paths.

| Source path relative to `share-meal/` | Screen / workflow |
| --- | --- |
| `app/(auth)/welcome.tsx` | Select Share food/donor or Collect food/NGO; pass selected role to login |
| `app/(auth)/login.tsx` | Sign in or create account using email/password; confirm password on signup; handle email-confirmation-required response |
| `app/(auth)/register.tsx` | Complete donor or NGO organization profile, address and map/device coordinates; optional phone; NGO registration number and radius |
| `app/(donor)/_layout.tsx` | Home, Post, History tabs; `donation/[id]` hidden from tab bar |
| `app/(donor)/index.tsx` | Own donations; all/active/claimed/expired filtering; post, history, inbox and sign-out actions |
| `app/(donor)/new-donation.tsx` | Food description, quantity, expiry duration, optional selected photo, pickup address/location; upload then publish |
| `app/(donor)/history.tsx` | Counts and filtering from actual donation records; claimed is a donation state, not proof of completed collection |
| `app/(donor)/donation/[id].tsx` | Donation detail and NGO requests; approve/reject; close listing; embedded pickup actions through request cards |
| `app/(ngo)/_layout.tsx` | Map, Browse, Requests tabs; `listing/[id]` hidden from tab bar |
| `app/(ngo)/index.tsx` | Nearby food map, radius circle, selectable markers/cards, location refresh and listing navigation; persisted radius selection |
| `app/(ngo)/listings.tsx` | Nearby listings; local text search over food/organization/quantity; distance or expiry sorting |
| `app/(ngo)/listing/[id].tsx` | Donor and pickup location, expiry, request creation, own request state, completion/cancellation actions |
| `app/(ngo)/my-requests.tsx` | Own requests; all/pending/approved/rejected filters; linked detail and pickup actions |
| `app/notifications.tsx` | Shared paginated inbox; mark one/all read; navigate to role-specific donation detail |
| `app/(tabs)/index.tsx`, `_layout.tsx` | Retained home redirect/template tab wrapper; routes onward according to auth/role |

Auth guard behavior: no user → welcome; session without completed organization → registration; registered user in auth or wrong role group → correct dashboard. Notifications are permitted for registered users of either role. These client guards improve navigation; backend authorization remains authoritative.

### 2.3 Components and supporting code

- `components/DonationCard.tsx`: food/photo, quantity, organization, distance, status and expiry; handles image failure. `RequestCard.tsx`: role-specific request details, donor review controls, optional NGO map and pickup actions. It tolerates embedded `pickups` as object or array.
- `components/PickupActions.tsx`: confirm complete/cancel, prevent duplicate local submissions, refresh caller after mutation. Both participants can use these operations under server ownership checks.
- `components/NotificationItem.tsx`: title/message/time and read state. Notification routing resides in the inbox screen, not this component.
- `components/LocationPickerMap.tsx`: fixed center pin, drag-to-select and address geocoding/reverse-geocoding using Expo Location; request-version guards discard stale lookup results. Coordinates remain usable when address lookup fails.
- `components/LocationPreviewMap.tsx`: non-interactive coordinate preview or missing-location state.
- `components/maps/Map.tsx`: native re-export of react-native-maps. `Map.web.tsx`: lazily imported Leaflet adapter, OpenStreetMap tiles, markers/circles, region animation and radius fitting; no Google web map key needed. It uses text content for marker tooltips and keyboard activation for markers.
- `components/ui/`: `Button`, `Input`, `Badge`, `BrandLogo`, `ScreenHeader`, `LoadingSpinner`, `StateMessage`, `Skeleton`, plus retained `collapsible` and platform `icon-symbol` helpers. Inputs include password visibility; buttons expose loading/disabled/focus states. Skeleton animation respects reduced motion.
- `components/skeletons/`: donation, request and notification loading placeholders. `constants/theme.ts` centralizes colors, spacing, radius, typography, shadows and motion values; fixed light styling follows `app.json` and `DESIGN.md`.
- Retained template helpers include `external-link.tsx`, `haptic-tab.tsx`, `hello-wave.tsx`, `parallax-scroll-view.tsx`, `themed-text.tsx`, `themed-view.tsx`, and theme/color-scheme hooks. They are not separate business services.
- `hooks/useLocation.ts`: foreground location permission, balanced-accuracy position, optional reverse geocoding, refresh and stale-response protection. There is no background tracking service.
- `hooks/useNow.ts`: focused-screen 30-second clock updates for displayed expiry. `utils/time.ts` treats historical timezone-naive timestamps as UTC and formats dates using `en-IN`; urgent means under one hour remaining.
- `utils/geo.ts`: coordinate normalization/range validation and 36-point spherical radius boundary. `utils/alert.ts` adapts native dialogs to browser alert/confirm.
- `scripts/reset-project.js` can move/delete app folders to recreate an Expo starter; `replace_safe_area.js` rewrites imports at an old hardcoded workspace path. Neither runs during normal application execution and neither was run here.

### 2.4 State management and API integration

There is no Redux, Zustand, React Query, GraphQL client or global business-data store. Auth is React Context; lists, forms, filters, selected markers, loading and errors use screen-local React state. Most screens reload on focus and pull-to-refresh, then reload after mutations. Some use refs/version counters to suppress duplicate actions or stale responses. Data models often use `any`; there is no shared generated API contract.

`share-meal/services/api.ts` creates a single Axios client from `EXPO_PUBLIC_API_URL`, sets JSON content type and a 15-second timeout, and reads the Supabase session before each request to add `Authorization: Bearer <access_token>`. The base URL is the host/root: wrappers already include `/api`. No localhost fallback exists in current `constants/config.ts`.

The response interceptor converts `{error: string}` or an error object/message into `ApiError`, preserving HTTP `status` and Axios `code`. There is no explicit application-level retry, refresh-on-401 replay, circuit breaker or offline mutation queue. Supabase SDK handles session refresh separately.

Domain wrappers are `auth.service.ts`, `donations.service.ts`, `requests.service.ts`, `pickups.service.ts`, `notifications.service.ts`. The backend's `GET /api/pickups` has no current frontend wrapper/caller; pickup data normally arrives embedded in request/detail responses.

Donation submission uploads the optional image before creating the row. Expiry is computed as UTC ISO from a client-selected duration; UI permits more than zero and at most 168 hours, with presets 2/4/6/12/24. Device/profile/manual coordinates initialize the location. Hardcoded map coordinates are a visual starting point, not automatically accepted as a valid location when none has been selected. On an ambiguous network failure after create, the screen searches own donations for a matching payload/time window before prompting a retry. This is reconciliation, not server idempotency. Failed create can leave an uploaded object behind.

### 2.5 Authentication and session management

`share-meal/lib/supabase.ts` lazily creates an anon-key client with AsyncStorage, `persistSession: true`, `autoRefreshToken: true`, `detectSessionInUrl: false`.

1. Signup calls `supabase.auth.signUp({email,password,options:{data:{preferred_role}}})`; login calls `signInWithPassword`.
2. If signup returns no session, UI asks the user to confirm email and return to sign in. No OTP, OAuth, password-reset, MFA or explicit auth callback screen is implemented.
3. `AuthContext.tsx` loads the session and `/api/auth/me`. Explicit HTTP 404 means incomplete registration; network/server failure produces account-load retry/sign-out UI rather than silently treating an existing account as unregistered.
4. Cache keys `auth.cache.user.v1`, `auth.cache.profile.v1`, `auth.cache.role.v1`, `auth.cache.isRegistered.v1` hydrate account presentation only when cached user matches session user. Backend state is subsequently refreshed. AsyncStorage is used, not an explicitly encrypted SecureStore implementation.
5. Auth state listener skips `INITIAL_SESSION` and `TOKEN_REFRESHED`, schedules account loading outside the SDK callback for other signed-in events, and clears state on signed-out events. Version checks prevent older account loads replacing newer state.
6. `preferred_role` metadata only initializes pending signup presentation. Actual authorization role comes from `app_users` through backend lookup, not client-selected navigation or editable metadata.
7. Sign-out first attempts to clear push token, then calls `supabase.auth.signOut({scope:'local'})` and clears account cache. This does not implement an application-wide token blacklist or force all other devices to sign out.

Exact live Supabase confirmation/password/signing-key settings are not defined in the repository. These are external configuration details, separate from the owner-confirmed working integration.

### 2.6 Direct Supabase calls and realtime

| Client path | Direct Supabase activity |
| --- | --- |
| `services/auth.service.ts` | Signup, password login, local sign-out |
| `context/AuthContext.tsx` | Session reads, auth event subscription and identity check during push registration |
| `services/api.ts` | Session read to attach access token |
| `services/donations.service.ts` | Session read; upload to `food_images`; construct public image URL |
| `lib/supabase.ts` | SDK client configuration |

**No direct frontend business-table reads/writes or database RPC calls were found.** The `.from('food_images')` usage is Storage, not a database table. Auth events are not Supabase Realtime table subscriptions. No `.channel()`, `postgres_changes`, or realtime publication configuration was found.

Image upload reads the selected URI into an ArrayBuffer, rejects empty bytes, creates `<user UUID>/<timestamp>-<random>.<extension>`, uploads without upsert with one-hour cache control, and stores the public URL as `food_donations.image_path`. MIME inference supports PNG/WebP/HEIC and defaults to JPEG. There is no checked-in bucket MIME/size restriction or image processing pipeline.

### 2.7 Notifications on the frontend

`lib/notifications.ts` enables native remote push only on Android outside Expo Go/StoreClient. iOS and web still have the inbox but do not register remote push. Dynamic import avoids loading the native push module on unsupported targets.

After complete registration, `AuthContext.tsx` requests permission, creates Android channel `share-meal`, gets an Expo push token using the EAS project ID, verifies the session still belongs to the expected account, and sends the token to the API. It handles token rotation and app-active registration refresh; permission denial clears the stored token. There is one token column per account, not a device registration table.

Root navigation installs foreground notification presentation and a response listener. A tap waits for authenticated registration, then opens `/notifications`; it does not directly use payload donation ID to bypass the inbox. The inbox loads on focus, polls every 30 seconds while not browsing older pages, refreshes on supported foreground push, deduplicates pagination, and links entries to donation detail. Unread count reflects loaded records, not a separate server-wide count.

## 3. Backend architecture

### 3.1 Framework, structure and middleware

`backend/` is Node.js CommonJS with Express **5.2.1**, exporting the app from `api/index.js` for Vercel and listening on `PORT`/3000 when executed directly. README recommends Node 22+, but `package.json` contains no `engines` pin. Dependencies: Supabase JS `^2.105.1`, CORS `^2.8.6`, dotenv `^17.4.2`, express-validator `^7.3.2`, Helmet `^8.1.0`, Morgan `^1.10.1`; PGlite `^0.5.17` is development-only. express-validator is declared but route validation uses custom checks.

There is no ORM, direct SQL connection, controller/service/repository class hierarchy, queue broker, cache or separate worker. Route handlers call a shared service-role Supabase JS client. Supabase PostgREST performs relational queries and RPC execution; major write transactions run in PostgreSQL functions.

Middleware order in `backend/api/index.js`:

1. Helmet response security headers.
2. `cors()` with default permissive origin handling.
3. JSON parser, maximum 10 MB.
4. Normalize undefined body to `{}`; reject non-object/array POST/PATCH/PUT bodies. Parsing also rejects malformed JSON; JSON primitive handling depends on parser rejection/this guard.
5. Morgan `dev` request logging.
6. Public health, auth routes with per-route authentication, and authenticated business routers.
7. JSON 404 and global error handler: invalid JSON 400, oversized body 413, other uncaught failures 500.

No custom rate limiter, API version prefix, OpenAPI definition, API-key consumer system, cookie session, CSRF middleware or explicit CORS allowlist is implemented. This is a bearer-token API; introducing cookie auth during migration would change the CSRF analysis.

### 3.2 Authentication and authorization

`backend/middleware/auth.js` requires a case-insensitive Bearer header with exactly one non-whitespace token. It calls `supabase.auth.getUser(token)` on every authenticated request, then reads `app_users.role` by verified user ID. Missing token and rejected identity return 401. Profile lookup failure/unavailable account verification returns 503. A valid Supabase user without an app profile receives `userRole = null`, enabling profile registration but not role-restricted business actions.

The API never trusts a caller-supplied actor ID. It passes `req.user.id` into workflows. It also does not use the Supabase JWT `role` claim as donor/NGO role: that database/platform claim and application role are different concepts.

| Operation | Authorization |
| --- | --- |
| Registration | Authenticated identity; donor/NGO only; existing registered role cannot change |
| Me / push token / inbox | Current authenticated user's account or notification rows |
| Radius preferences | NGO only; update own profile |
| Create donation / own list | Donor only; donation owner derived from identity |
| Nearby list | NGO only; valid supplied center/radius |
| Donation detail | Donor sees only own donation; NGO sees available/pending donations, or closed/claimed donations if it has its own request |
| Request donation | NGO role plus workflow availability/expiry/unique-request checks |
| Approve / reject / manually expire | Owning donor; role gate in HTTP and ownership in workflow |
| List pickups | Donor/NGO; relational owner filter |
| Complete / cancel | Either owning donor or request's NGO, enforced by SQL workflow; HTTP handler has no separate donor-only gate |

NGO detail/request access is **not** constrained to its stored geographic radius. Radius filters discovery; a known available/pending ID can be opened/requested outside that radius. Registration numbers are unique strings, not externally verified NGO credentials. No admin role or approval service exists.

Because backend uses a service-role client, application authorization and database workflow checks are critical. Business-table RLS does not automatically scope this privileged server client's reads to the end user.

### 3.3 Complete HTTP endpoint catalogue

There are **19 explicitly implemented method/path operations**. Express/CORS may supply framework-level HEAD/OPTIONS behavior; those are not separate domain handlers. All responses below are JSON. Omitted mutation body means `{}` is acceptable unless fields are required. All endpoints except health require `Authorization: Bearer <Supabase access token>`. Registration is authenticated despite an older “partially public” entry-point comment.

Common error envelope is `{"error":"message"}`. Success is 200 unless stated. No DELETE, donation-edit, password-login backend, admin, search-specific, image-upload API, webhook or push-worker endpoint exists.

#### Auth and health

| Method/path | Request | Success | Main endpoint-specific errors / data access |
| --- | --- | --- | --- |
| `GET /api/health` | None; public | `{status:"ok",timestamp:<ISO string>}` | Liveness only; no database check |
| `POST /api/auth/register` | `{role:"donor"\|"ngo",phone?:string,organizationData:object}` | `{success:true,userId:<UUID>,role}` | 400 invalid input; 409 attempted role change; workflow errors below. Calls `register_food_profile` |
| `GET /api/auth/me` | None | `{user:<AppUser>,profile:<Donor\|Ngo\|null>,registrationComplete:boolean}` | 404 base profile absent; 500 account/organization load failure. Reads base and role-specific profile |
| `PATCH /api/auth/preferences` | `{notification_radius_km:integer}` | `{profile:<Ngo>}` | 403 non-NGO; 400 outside 1–100 or non-integer; 404 NGO row absent; 500 update failure |
| `PATCH /api/auth/push-token` | `{expo_push_token:string\|null}`; empty string clears too | `{success:true}` | 400 invalid/missing token or database failure; 404 account absent. Updates own base row |

Registration organization fields: donor requires `organization_name` (trimmed nonempty, ≤255), address (trimmed nonempty, ≤2000), latitude and longitude. NGO instead requires `ngo_name` (≤255), `registration_number` (≤100), address and coordinates, and optional integer `notification_radius_km` defaulting to 5 in range 1–100. Phone may be absent/null or a string ≤20; it is not verified. Coordinates accept finite numbers or nonblank numeric strings within latitude ±90/longitude ±180. Identity/email come from Supabase user, not request body. Push token must match `ExponentPushToken[...]` or `ExpoPushToken[...]`.

#### Donations

| Method/path | Request | Success | Main endpoint-specific behavior/errors |
| --- | --- | --- | --- |
| `POST /api/donations` | `{food_type,quantity,latitude,longitude,expiry_time,address?,image_path?}` | **201** `{donation:<Donation>}` | Donor only. Calls `create_food_donation`, then awaits scoped safe push delivery. 400 validation/RPC error; 403 role |
| `GET /api/donations` | Donor: no fields. NGO: query `lat`, `lng`, optional `radius` default 5 | `{donations:<Donation[]\|NearbyDonation[]>}` | Calls expiry first. Donor gets own rows newest first; NGO calls nearby RPC, then filters expired/invalid timestamps again. 400 invalid geo/query or query failure; 403 missing role |
| `GET /api/donations/:id` | UUID path | `{donation:<Donation & {donors:DonorSummary}>,requests:<RequestWithPickup[]>}` | Calls expiry first. Donor owner filtering; NGO restrictions as above. Requests oldest first. 400 invalid ID/request query; 403 missing role; 404 inaccessible/missing donation or donation-query failure |
| `PATCH /api/donations/:id/expire` | UUID path; no fields | `{success:true}` | Owning donor; workflow action `expire`; safe push delivery scoped to donation |

Create validation: `food_type` trimmed nonempty ≤500; `quantity` trimmed nonempty ≤100; valid coordinates; optional address string ≤2000; optional truthy image URL HTTP(S) ≤2048; `expiry_time` must be a nonempty parseable string after server current time. Empty image string is accepted. Backend does not enforce UI's 168-hour maximum, image domain ownership, MIME or food quantity units. `image_path` is a URL despite its name.

`DonorSummary` contains `organization_name,address,latitude,longitude`. Donor detail requests embed `ngos:{ngo_name,address,latitude,longitude}`; NGO detail requests are restricted to its own rows and omit NGO organization joins. Both embed `pickups(*)`.

#### Requests and pickups

| Method/path | Request | Success | Main endpoint-specific behavior/errors |
| --- | --- | --- | --- |
| `POST /api/requests` | `{donation_id:<UUID>}` | **201** `{request:<PickupRequest>}` | NGO only; workflow `request`; push scoped to supplied donation |
| `GET /api/requests/mine` | None | `{requests:<OwnRequest[]>}` | NGO only; expiry first; own requests newest first; 500 query failure |
| `PATCH /api/requests/:id/approve` | UUID; `{scheduled_time?:ISO string\|null}` | `{success:true,pickup:<Pickup>}` | Owning donor; workflow `approve`; push scoped to returned donation |
| `PATCH /api/requests/:id/reject` | UUID; body optional | `{success:true}` | Owning donor; workflow `reject`; same optional schedule parsing is run if supplied, though reject does not use schedule |
| `GET /api/pickups` | None | `{pickups:<OwnedPickup[]>}` | Donor/NGO owner-filtered relational join; ascending scheduled time; 403 incomplete role, 500 query failure |
| `PATCH /api/pickups/:id/complete` | UUID; no fields | `{success:true,pickup:<Pickup>,donation_id:<UUID>}` | Authorized participant; workflow `complete`; safe push attempt |
| `PATCH /api/pickups/:id/cancel` | UUID; no fields | `{success:true,pickup:<Pickup>,donation_id:<UUID>}` | Authorized participant; workflow `cancel`; safe push attempt |

All path IDs are UUID-validated with a regex; malformed IDs return 400 before business queries. Approve/reject validate a supplied schedule string; approval SQL requires it to be at/after database now and strictly before food expiry. Null/omitted schedule is allowed. Current donor UI calls approve without a schedule. Request/approve/reject/expire/complete/cancel return mapped workflow errors.

`OwnRequest` = every pickup-request column plus `pickups(*)` and `food_donations:{food_type,quantity,address,expiry_time,status,image_path,latitude,longitude,donors:{organization_name,address,latitude,longitude}}`.

`OwnedPickup` = every pickup column plus `pickup_requests:{ngo_id,donation_id,ngos:{ngo_name},food_donations:{donor_id,food_type,quantity,expiry_time,donors:{organization_name,address}}}`. Inner joins and role-specific nested filters restrict ownership.

#### Notifications

| Method/path | Request | Success | Main endpoint-specific behavior/errors |
| --- | --- | --- | --- |
| `GET /api/notifications` | Optional query `cursor` | `{notifications:<InboxNotification[]>,nextCursor:string\|null}` | First attempts push recovery/delivery for caller, then reads own inbox; 400 invalid cursor; 500 query failure |
| `PATCH /api/notifications/:id/read` | UUID; no fields | `{success:true}` | Updates only caller-owned row; 400 invalid UUID/query failure; 404 absent/inaccessible row |
| `PATCH /api/notifications/read-all` | No fields | `{success:true}` | Marks caller's unread rows; 400 query failure |

Page size is fixed at 50. Sort is `created_at DESC,id DESC`; cursor is base64url JSON `{id,created_at}`. Query uses strict “older time, or same time and smaller ID.” Validation limits cursor to 512 characters, validates UUID and timestamp syntax/date. `nextCursor` is returned whenever exactly 50 rows arrive, so a final empty page can follow. Cursor is not an authorization token; ownership filter is always applied.

`InboxNotification` exposes only `id,title,message,is_read,created_at,donation_id,request_id`. Push attempts, token, ticket and error are deliberately omitted.

#### Response record formats and error mapping

Rows returned with `*` use the columns documented in section 4; examples of principal shapes:

```text
AppUser = {id,role,email,phone,expo_push_token,created_at}
Donor = {user_id,organization_name,address,latitude,longitude,location}
Ngo = {user_id,ngo_name,registration_number,address,latitude,longitude,
       location,notification_radius_km}
Donation = {id,donor_id,food_type,quantity,address,image_path,latitude,
            longitude,location,expiry_time,status,created_at}
NearbyDonation = {id,food_type,quantity,address,image_path,latitude,longitude,
                  expiry_time,status,created_at,distance_km,organization_name}
PickupRequest = {id,donation_id,ngo_id,status,request_time}
Pickup = {id,request_id,scheduled_time,status,completed_at}
```

UUIDs/enums/timestamps serialize as strings; null columns can be null. Geography is returned through raw Supabase row serialization when `*` is used, not a documented GeoJSON DTO. Exact geography encoding and numeric JSON representation should be contract-tested before swapping database drivers. The frontend already normalizes coordinates in several paths and accepts pickup relation object/array differences.

`backend/lib/validation.js` maps SQLSTATE `P0002`→404, `42501`→403, `23505`→409, `23514`→409, `22023`→400; unmapped errors become generic 500. Known workflow messages pass through. Some other handlers return Supabase error messages with 400, and registration's catch returns its exception message with 500. Error handling is therefore not globally uniform. All protected routes can additionally return auth 401/503; parser/global errors include 400/413/500; unknown routes return 404.

### 3.4 Business logic and external integrations

- `lib/validation.js`: finite coordinate/text/UUID checks and SQLSTATE mapping.
- `lib/expiry.js`: invokes `expire_old_donations`. Called by donation list/detail and NGO request-history reads; no timer/cron is configured.
- `routes/auth.js`: validates profile registration, immutable role, own preferences/push-token updates and full profile reads.
- Donation/request/pickup handlers validate and dispatch workflows; core consistency and lifecycle rules are in migration 003/005 functions.
- `lib/supabase.js`: validates URL/service key, creates singleton client with session persistence and refresh disabled. End-user authentication uses `getUser(token)` rather than replacing the server client's privileged session.
- `lib/push-notifications.js`: calls Expo Push API `https://exp.host/--/api/v2/push/send`, using built-in fetch and an eight-second timeout. Mobile push delivery downstream uses Expo/EAS-configured FCM; backend does not directly invoke Firebase Admin SDK.
- `scripts/migrate.js`: operational Supabase Management API client at `https://api.supabase.com/v1/projects/<ref>/database/query`; this is not a runtime dependency or HTTP endpoint.
- Native maps/geocoding and OpenStreetMap tiles are frontend integrations. There is no payment, email-sending SDK, SMS provider, food verification service or NGO registry integration in backend source. Authentication email is managed by Supabase configuration.

### 3.5 Push delivery lifecycle

Transactional database triggers save inbox rows. After relevant writes, route handlers await `deliverSafely({donationId})`; inbox GET calls it with `{userId}`.

1. Recover `sending` rows whose `push_updated_at` is older than five minutes to `failed`, within supplied scope.
2. Select oldest pending/failed rows, attempts <3, maximum 100, joined to current account token.
3. Optimistically claim each row by matching ID, current eligible status and prior attempt count; set `sending`, increment attempts, snapshot token/time.
4. Missing/invalid token → `skipped`; otherwise send a batch with title/message, default sound, Android channel `share-meal`, and data `{route:'/notifications',notificationId,donationId}`.
5. Expo accepted ticket → `sent` and ticket ID. Rejected ticket or HTTP/network/result-shape failure → `failed` with diagnostic. `DeviceNotRegistered` clears account token only if it still equals the rejected token.
6. `deliverSafely` logs delivery failure but preserves successful business response and saved inbox rows.

`sent` means Expo accepted the immediate ticket, not confirmed phone display. No receipt polling, scheduled retry, external worker, dead-letter queue or at-most-once phone delivery guarantee exists. Retries depend on later scoped API activity; skipped notifications are not automatically revived when a token is subsequently registered. Batch limit and maximum attempts can leave backlog. Crash after external acceptance but before database status update can produce a later duplicate push. These are delivery semantics, not evidence that the owner's working app is malfunctioning.

## 4. Database architecture

### 4.1 Ownership and schema reconstruction

Database is owner-confirmed hosted and connected in Supabase. Application code uses PostgreSQL via Supabase/PostgREST, PostGIS, Supabase Auth and Storage. The catalogue below reconstructs the **checked-in intended final schema**, starting with `share-meal/schema.sql` and applying migration order from `backend/scripts/migrate.js`. Live system catalogs were not queried in this task; extra dashboard-created policies/functions/extensions cannot be exhaustively inferred from source. Supabase-managed `auth`/`storage` internals are not fully defined in this repository.

Migration order:

1. Initial `share-meal/schema.sql` once for a new database.
2. `share-meal/migrations/001_timestamptz.sql`: conditionally convert seven timestamp columns from timezone-naive UTC and recreate nearby search.
3. `backend/scripts/migrations.sql`: legacy push-token column, storage policies, geo helpers and original expiry function.
4. `share-meal/migrations/002_nearby_donations_no_expiry_filter.sql`: historical nearby search replacement.
5. `003_atomic_workflows.sql`: image URL TEXT, seven RLS tables, privileges/indexes, registration/workflow/expiry functions.
6. `004_nearby_food.sql`: final nearby RPC with TEXT URL, radius/coordinate validation, expiry filtering, restricted execute and PostgREST reload.
7. `005_notifications.sql`: notification references/delivery fields, guarded notification triggers, create-donation RPC and PostgREST reload.

Runner accepts management token from a private file or `SUPABASE_ACCESS_TOKEN`, derives project reference from Supabase URL, checks existing schema, strips per-file BEGIN/COMMIT wrappers, applies combined SQL in one transaction, then verifies protected tables/permissions/types. It has no version-history table like Flyway. Running old SQL alone can replace newer functions, so order matters. Initial schema is not fully rerunnable: unconditional type/table creation would conflict. The runner was only read, not executed.

### 4.2 Types, columns and constraints

PostGIS is enabled with `CREATE EXTENSION IF NOT EXISTS postgis`. Four PostgreSQL enum types:

| Type | Values |
| --- | --- |
| `user_role` | `donor`, `ngo` |
| `donation_status` | `available`, `pending`, `claimed`, `expired` |
| `request_status` | `pending`, `approved`, `rejected` |
| `pickup_status` | `scheduled`, `completed`, `cancelled` |

In the tables below, “nullable” reflects DDL, not whether API normally supplies the field. A DEFAULT does not imply NOT NULL. Every FK listed as CASCADE uses `ON DELETE CASCADE`; no explicit update action is declared.

#### `public.app_users`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `id` | UUID | Primary key, nonnull; supplied from Supabase Auth; no declared FK to `auth.users` |
| `role` | user_role | NOT NULL |
| `email` | VARCHAR(255) | NOT NULL, UNIQUE |
| `phone` | VARCHAR(20) | Nullable |
| `expo_push_token` | VARCHAR(255) | Nullable; one per account |
| `created_at` | TIMESTAMPTZ | Nullable; default CURRENT_TIMESTAMP |

#### `public.donors`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `user_id` | UUID | PK and FK → app_users.id, CASCADE |
| `organization_name` | VARCHAR(255) | NOT NULL |
| `address` | TEXT | NOT NULL |
| `latitude` | DECIMAL(10,8) | NOT NULL |
| `longitude` | DECIMAL(11,8) | NOT NULL |
| `location` | GEOGRAPHY(POINT,4326) | Nullable; maintained by trigger |

#### `public.ngos`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `user_id` | UUID | PK and FK → app_users.id, CASCADE |
| `ngo_name` | VARCHAR(255) | NOT NULL |
| `registration_number` | VARCHAR(100) | NOT NULL, UNIQUE |
| `address` | TEXT | NOT NULL |
| `latitude` | DECIMAL(10,8) | NOT NULL |
| `longitude` | DECIMAL(11,8) | NOT NULL |
| `location` | GEOGRAPHY(POINT,4326) | Nullable; maintained by trigger |
| `notification_radius_km` | INT | Nullable; default 5 |

#### `public.food_donations`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `id` | UUID | PK; default gen_random_uuid() |
| `donor_id` | UUID | NOT NULL; FK → donors.user_id, CASCADE |
| `food_type` | TEXT | NOT NULL; no category FK |
| `quantity` | VARCHAR(100) | NOT NULL; free-text units |
| `address` | TEXT | Nullable |
| `image_path` | TEXT | Nullable; initial VARCHAR(255), widened in 003 |
| `latitude` | DECIMAL(10,8) | NOT NULL |
| `longitude` | DECIMAL(11,8) | NOT NULL |
| `location` | GEOGRAPHY(POINT,4326) | Nullable; maintained by trigger |
| `expiry_time` | TIMESTAMPTZ | NOT NULL |
| `status` | donation_status | Nullable; default available |
| `created_at` | TIMESTAMPTZ | Nullable; default CURRENT_TIMESTAMP |

#### `public.pickup_requests`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `id` | UUID | PK; default gen_random_uuid() |
| `donation_id` | UUID | NOT NULL; FK → food_donations.id, CASCADE |
| `ngo_id` | UUID | NOT NULL; FK → ngos.user_id, CASCADE |
| `status` | request_status | Nullable; default pending |
| `request_time` | TIMESTAMPTZ | Nullable; default CURRENT_TIMESTAMP |

Named constraint `unique_ngo_request UNIQUE(donation_id,ngo_id)` prevents a second request by the same NGO for the same donation, including after rejection/cancellation.

#### `public.pickups`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `id` | UUID | PK; default gen_random_uuid() |
| `request_id` | UUID | NOT NULL, UNIQUE; FK → pickup_requests.id, CASCADE |
| `scheduled_time` | TIMESTAMPTZ | Nullable |
| `status` | pickup_status | Nullable; default scheduled |
| `completed_at` | TIMESTAMPTZ | Nullable |

#### `public.notifications`

| Column | Type | Null/default/constraint |
| --- | --- | --- |
| `id` | UUID | PK; default gen_random_uuid() |
| `user_id` | UUID | NOT NULL; FK → app_users.id, CASCADE |
| `title` | VARCHAR(255) | NOT NULL |
| `message` | TEXT | NOT NULL |
| `is_read` | BOOLEAN | Nullable; default FALSE |
| `created_at` | TIMESTAMPTZ | Nullable; default CURRENT_TIMESTAMP |
| `donation_id` | UUID | Nullable; FK → food_donations.id, ON DELETE SET NULL; added 005 |
| `request_id` | UUID | Nullable; FK → pickup_requests.id, ON DELETE SET NULL; added 005 |
| `push_status` | TEXT | NOT NULL; final default pending. Initial addition default skipped preserves preexisting history |
| `push_attempts` | INT | NOT NULL; default 0 |
| `push_ticket_id` | TEXT | Nullable |
| `push_token` | TEXT | Nullable; token snapshot for delivery |
| `push_error` | TEXT | Nullable |
| `push_updated_at` | TIMESTAMPTZ | Nullable |

Application push states are `pending`, `sending`, `sent`, `failed`, `skipped`; they are not a database enum or CHECK constraint.

### 4.3 Relationships, constraints and indexes

An app user has zero or one donor row and zero or one NGO row structurally. Intended business model chooses exactly one by role, but DDL does not enforce role/profile correspondence or prevent both subtype rows. Supabase Auth identity and app_users share UUID by application convention, without a declared FK or automatic signup trigger. Deleting an Auth account alone is therefore not specified to cascade application data; live fixture cleanup explicitly deletes app_users separately.

Donor → many donations; donation → many requests; NGO → many requests; request → at most one pickup; user → many notifications. Notification donation/request links are optional historical pointers. Cascading business deletion does not delete stored image objects.

Indexes beyond PK/UNIQUE-generated indexes:

| Index | Definition / source |
| --- | --- |
| `food_donations_location_idx` | GiST(location), migration 003 |
| `ngos_location_idx` | GiST(location), 003 |
| `food_donations_donor_idx` | (donor_id,created_at DESC), 003 |
| `pickup_requests_ngo_idx` | (ngo_id,request_time DESC), 003 |
| `notifications_user_idx` | (user_id,created_at DESC), 003 |
| `notifications_pending_push_idx` | (push_status,created_at), 005 |

No explicit CHECK constraints enforce coordinate bounds, radius, future expiry, allowed push states, nonnegative attempts or lifecycle consistency. Those checks are in API/workflows where implemented. There is no partial unique index enforcing one approved request per donation independently of workflow locking, and no explicit index matching the full three-column inbox cursor. These are design observations, not measured performance failures.

### 4.4 Complete application function/RPC inventory

All functions below are defined without `SECURITY DEFINER` and therefore use invoker permissions. Restricted business functions rely on service-role invocation. Functions in 003–005 set `search_path = public`; earlier base helpers do not all explicitly set it.

| Function/signature | Return | Logic / caller |
| --- | --- | --- |
| `sync_geography_location()` | trigger | Build SRID 4326 geography from longitude then latitude; donor/NGO/donation triggers |
| `get_nearby_donations(p_lat FLOAT,p_lng FLOAT,p_radius_km FLOAT DEFAULT 5)` | TABLE | Final 004 definition: available/pending and unexpired food, valid center and radius (0,100], ST_DWithin in meters, distance/order via ST_Distance, donor organization join; donations GET |
| `get_nearby_ngos(p_lat FLOAT,p_lng FLOAT)` | TABLE(user_id UUID,ngo_name VARCHAR,expo_push_token VARCHAR) | Each NGO's saved location/radius and account token; defined helper, no current backend runtime call found |
| `register_food_profile(p_user_id UUID,p_email TEXT,p_role user_role,p_phone TEXT,p_profile JSONB)` | void | Transaction advisory lock per identity, immutable existing role, upsert base/profile atomically; auth register |
| `change_food_workflow(p_action TEXT,p_id UUID,p_user_id UUID,p_scheduled_time TIMESTAMPTZ DEFAULT NULL)` | JSONB | Request/approve/reject/expire/complete/cancel with role/owner checks and row locks; domain mutations |
| `expire_old_donations()` | void | Mark available/pending food at/past expiry expired, reject pending requests for expired food; read-triggered expiry |
| `record_food_notification()` | trigger | Guarded transactional inbox creation for food insert/request status/pickup status; migration 005 |
| `create_food_donation(p_user_id UUID,p_donation JSONB)` | JSONB | Require donor subtype, enable notification transaction flag, insert food, return row JSON; donation POST |

Nearby return columns are `NearbyDonation` in section 3.3. `get_nearby_donations` changed multiple times; the final 004 implementation restores expiry filtering and returns TEXT image URL. Do not infer current behavior from migration 002's filename alone.

The workflow resolves the donation from input ID, locks donation `FOR UPDATE`, then relevant request/pickup rows. Locking serializes operations for one donation; failed writes roll back the whole RPC. Registration uses `pg_advisory_xact_lock(hashtextextended(user UUID,0))` even when no account row exists.

### 4.5 Exact lifecycle behavior

| Action | Preconditions | Persisted changes |
| --- | --- | --- |
| Create | HTTP donor role; SQL donor row; HTTP validates fields/future expiry | New available donation; nearby NGO inbox notifications |
| Request | NGO; available/pending donation with expiry > NOW(); unique donation/NGO request pair | Insert pending request; donation pending; donor notification |
| Approve | Owning donor; pending request; food available/pending and not expired; optional schedule within safe window | Donation claimed; selected request approved; pending competitors rejected; scheduled pickup inserted; affected NGO notifications |
| Reject | Owning donor; same request/food/expiry availability checks | Request rejected; donation available only if no pending requests remain; declined notification |
| Manual expire | Owning donor; donation not claimed | Donation expired; pending requests rejected; listing-closed notifications; returns success only |
| Automatic expire | Read-triggered expiry call; food available/pending and expiry ≤NOW() | Donation expired; pending requests rejected; no transaction notification flag set |
| Complete | Owning donor or request NGO; pickup scheduled | Pickup completed and completed_at NOW(); donation remains claimed; request remains approved; both participants notified |
| Cancel | Same participant authorization; pickup scheduled | Pickup cancelled; request rejected; donation available if expiry >NOW(), otherwise expired; both participants notified |

`claimed` means a request won approval, not necessarily food already handed over. Completion does not introduce a completed donation state. Claimed donations are not automatically expired by `expire_old_donations`; completion itself does not reject an expired timestamp. Notification on cancellation is generated when pickup changes; subsequent request rejection suppresses a redundant declined notification when a cancelled pickup exists. Reopening food does not trigger a new nearby-food broadcast because that trigger is INSERT-only.

`change_food_workflow` enables transaction-local `sharemeal.atomic_notifications='on'`. `create_food_donation` does likewise. `record_food_notification` exits unless this flag is present, supporting old API rolling releases without duplicate legacy notifications. Automatic expiry does not set the flag, so its rejected requests do not receive these trigger-created inbox messages. The flag resets at transaction end.

Raw workflow results also include internal contextual fields: request returns `{request,donor_id,food_type}`; approve returns `{success,pickup,ngo_id,food_type,donation_id}`; reject returns `{success,ngo_id,food_type,donation_id}`; HTTP handlers expose only the subsets listed in section 3.3.

### 4.6 Triggers

| Trigger | Table/event | Function |
| --- | --- | --- |
| `update_donor_location` | donors BEFORE INSERT or UPDATE OF latitude,longitude | sync_geography_location |
| `update_ngo_location` | ngos BEFORE INSERT or UPDATE OF latitude,longitude | sync_geography_location |
| `update_donation_location` | food_donations BEFORE INSERT or UPDATE OF latitude,longitude | sync_geography_location |
| `notify_food_created` | food_donations AFTER INSERT | record_food_notification |
| `notify_request_changed` | pickup_requests AFTER INSERT or UPDATE OF status | record_food_notification |
| `notify_pickup_changed` | pickups AFTER UPDATE OF status | record_food_notification |

No auth.users profile-creation trigger, updated_at trigger, image cleanup trigger or scheduled-expiry database job is declared.

### 4.7 RLS, grants, Storage and realtime

Migration 003 enables RLS on all seven application tables and revokes **all table privileges** from `anon` and `authenticated`, granting all to `service_role`. It creates no user-facing app-table policies. Thus both direct business reads and writes are intentionally unavailable to ordinary SDK clients, rather than implementing per-owner client policies. It does not use `FORCE ROW LEVEL SECURITY`. Existing policies created outside these files are not enumerated here.

Execution on workflow, registration, nearby helpers and expiry is revoked from PUBLIC/anon/authenticated and granted to service_role. Migration 004 reapplies nearby execute restrictions after replacing the function. Migration 005 similarly restricts create-donation and revokes public/authenticated execute on notification trigger function. Geography sync is not explicitly hardened with the same revoke statements in checked-in SQL; this trigger function is not a direct business API.

Storage bucket **`food_images`** is declared public in `schema.sql` with `ON CONFLICT DO NOTHING` (it does not change an already-existing bucket's public flag). Two `storage.objects` policies are declared/recreated in initial and backend SQL:

- `Public Access`: SELECT where `bucket_id = 'food_images'`.
- `Authenticated Uploads`: INSERT where bucket matches, `auth.role()='authenticated'`, and first object folder equals `auth.uid()::text`.

Uploads are identity-folder restricted, not donor-role restricted. No application-defined UPDATE/DELETE policies, cleanup, signed URL flow, private bucket, transformation pipeline, MIME/size bucket settings or image metadata table is present. Public URLs remain accessible independently of API ownership while objects exist.

No Supabase Realtime publication/subscription setup is in included SQL/source. UI updates use HTTP focus/refresh/polling and native push events.

### 4.8 Frontend/backend/database responsibility boundary

Frontend → Supabase Auth for credentials/session; frontend → Supabase Storage for bytes/public image URL; frontend → Express for every business operation. Express verifies identity/role, then uses privileged Supabase queries/RPCs. PostgreSQL handles joins, FKs, enums, geography, transactional state changes and inbox triggers. Backend sends external push after database work. This split is central to migration planning: replacing Express alone leaves considerable business logic in PostgreSQL.

## 5. Infrastructure and deployment

### 5.1 Current deployment

- **Backend: deployed Vercel API**, owner-confirmed and health-checked. `backend/vercel.json` builds `api/index.js` with `@vercel/node` and routes `/api/(.*)` to that function. Recorded URL: `https://share-meal-six.vercel.app/`. Local `.vercel/project.json` contains project linkage, not a complete remote deployment description. No cloud configuration was changed.
- **Database/Auth/Storage: connected hosted Supabase**, owner-confirmed. PostgreSQL project URL/service key select backend project; frontend URL/anon key select Auth/Storage project. Provider region, compute tier, connection limits, backups/PITR and exact live function/policy catalog were not read.
- **Frontend: working Expo React Native application**, owner-confirmed. Android/iOS bundle identifiers are `com.anirudh.sharemeal`; scheme is `sharemeal`; orientation portrait; light appearance; iOS tablet support enabled. EAS project linkage is configured in app.json with optional env override. No frontend production web hosting provider/domain is established by static export files alone.
- **Build delivery: Expo EAS**, development, preview and production profiles. Local preview APK exists; this is additional artifact evidence, not a claim about store publication.
- **Maps:** native Google Maps API config, web Leaflet/OpenStreetMap tiles. Expo Location uses platform geocoding/location capabilities.
- **Push:** Expo Push API and EAS/FCM Android credentials. Firebase Android configuration exists locally and package identifier matches app.json. No iOS APNs integration is enabled by current code.

`VERIFICATION.md` records a Vercel deployment on 2026-11-20, runtime source `498c3a6`, and passing live API/PostGIS checks then. Current source baseline is later. Health response does not identify deployed commit, so exact source/deployment parity was not independently established. No AWS resource is defined in the current included application.

### 5.2 Environment variables and non-secret purposes

Values are deliberately omitted, including locally present credentials.

| Variable | Consumer | Purpose / handling |
| --- | --- | --- |
| `EXPO_PUBLIC_SUPABASE_URL` | frontend config.ts | Auth/Storage project URL; public bundle configuration |
| `EXPO_PUBLIC_SUPABASE_ANON_KEY` | frontend config.ts | Public client key, governed by Supabase permissions; never substitute service role |
| `EXPO_PUBLIC_API_URL` | frontend config.ts/Axios | API host/root; endpoints add `/api` themselves |
| `EXPO_PUBLIC_GOOGLE_MAPS_API_KEY` | app.config.js | Fallback native Maps key; native app/client configuration, restrict appropriately at provider |
| `GOOGLE_MAPS_API_KEY` | app.config.js | Preferred native Maps config input over EXPO_PUBLIC fallback |
| `EAS_PROJECT_ID` | app.config.js | Override configured EAS project ID; token registration reads resulting Expo extra |
| `GOOGLE_SERVICES_JSON` | app.config.js | Preferred path to Firebase Android app config, including EAS file variable |
| `GOOGLE_SERVICES_FILE` | app.config.js | Alternate path; default local `./google-services.json` |
| `SUPABASE_URL` | backend server + migration runner | Server project URL and management project-reference derivation |
| `SUPABASE_SERVICE_KEY` | backend/lib/supabase.js | Privileged service-role credential, backend only |
| `PORT` | backend entry point | Local HTTP port, default 3000 |
| `SUPABASE_ACCESS_TOKEN` | scripts/migrate.js | Optional Supabase personal management token; private file alternative supported; not needed at runtime |
| `VERCEL_OIDC_TOKEN` | local backend env name observed | Vercel tooling credential; no application source consumer found |
| `EXPO_OS` | template external-link/haptic-tab helpers | Expo platform build variable, not a user secret |

`backend/lib/env.js` loads `.env.local` then `.env`; existing process variables take precedence. Backend initialization fails on missing/invalid Supabase configuration. Frontend checks required URL/key/API host, rejects placeholders, and displays service-unavailable UI if missing. Maps-configured boolean is exposed in Expo extra; it does not validate remote Maps permissions. Root documentation's old localhost fallback claim does not match current code.

### 5.3 Build, packaging and operational scripts

| Project/config | Existing behavior |
| --- | --- |
| Frontend npm scripts | start, android, ios, web via Expo; lint; typecheck; destructive starter reset helper |
| Backend npm scripts | start via node; dev via node --watch; test via Node test runner |
| `share-meal/eas.json` development | Development client, internal distribution |
| EAS preview | Internal distribution, Android APK |
| EAS production | Auto-increment version; EAS remote version source |
| Expo app config | Router, notifications, splash, datetimepicker, location and image-picker plugins; native permissions; static web output |
| Root `.easignore` | Upload only app subtree/root ignore file; exclude backend, env, dependencies, generated native folders, private signing/service-account files; include Firebase app config |
| App `.easignore` / `.gitignore` | Keep local/generated files and secrets out; Firebase app config excluded from Git but included for builds |
| Backend `.vercelignore` | Exclude env files, tests and scripts from function deployment |

README documents `eas build --platform android --profile preview` and Expo Android/web/all exports. Exports under `output/` use Metro and contain native Hermes bundles/static web assets. Source has no custom Metro/Babel configuration, automatic EAS submission/release workflow, EAS Update channel configuration, backend cron, IaC or automated CI pipeline in included scope. Default SDK tooling supplies much of build configuration.

### 5.4 Existing test evidence and limits

The review inspected tests without running them; documentation-only checks do not require executing application or live database workflows.

- `backend/tests/api.test.js`: eight mocked-Supabase regressions for body validation, bearer handling, coordinates/IDs, role/schedule checks, workflow actor identity and radius.
- `backend/tests/workflows.test.js`: fifteen PGlite regressions loading real enums/tables and migrations 003/005 for lifecycle, uniqueness, ownership, rollback, permissions and transactional notifications. PostGIS is replaced with POINT/shim distance; final nearby migration 004 and actual concurrent multi-connection races are not proven by these tests.
- `backend/tests/push.test.js`: six mocked database/fetch tests for payload, skip, invalid token, failure/attempt limit, token rotation safety and stale sending recovery.
- `backend/tests/live-fixtures.js`: creates real temporary Auth/accounts/food and cleanup; credentials stored in OS temp. `live-api.js` signs into fixtures and exercises real query/workflow/inbox behavior against local or supplied deployed API. These mutate data and were not run.
- `VERIFICATION.md` records 29 passing regressions, typecheck/lint, JS exports, live geo/workflow checks and emulator flows on 2026-11-20. Historical dependency audit counts are not a fresh audit result.

Owner-confirmed app operation is preserved as current operational evidence. Specific future migration acceptance checks remain necessary even for a working existing system.

## 6. Java Spring Boot migration assessment

Everything in this section is **proposed**. No Java scaffolding or implementation was added. A Java API migration does not require leaving Supabase or replacing the React Native frontend.

### 6.1 Recommended boundary and migration inventory

Recommend a **modular Spring Boot monolith**, retaining Supabase PostgreSQL/PostGIS, Auth and Storage initially. This application has one coherent donation lifecycle and shared transactions; microservices would introduce coordination costs without evidence of independent scale requirements.

| Existing responsibility | Migration work |
| --- | --- |
| Express entry point, routing and JSON handling | Spring MVC controllers preserving all 19 operations, wrappers/statuses/bodyless actions; explicit JSON DTO validation and exception mapping |
| `middleware/auth.js` | Spring Security bearer resource-server authentication; authoritative app_users role resolution; owner checks |
| `routes/auth.js` | Account/profile service, immutable-role registration, organization validation, preferences, push-token and me contract |
| Donation queries/create/closure | Donation service/repository, owner scopes, nearby PostGIS query, future expiry validation and existing response joins |
| Request decisions | Transactional request service retaining uniqueness, donation lock order, sibling rejection and rollback |
| Pickup lifecycle | Participant authorization and complete/cancel transaction rules, with explicit decisions about existing expiry semantics |
| Notifications/read state/pagination | Inbox service preserving keyset cursor and projection; creation stays atomic with business mutations |
| `lib/push-notifications.js` | Java Expo push HTTP adapter, claim/recovery/retry/token cleanup, bounded timeout and internal delivery records |
| `lib/expiry.js` | Preserve lazy expiry at compatibility stage; evaluate separately whether scheduled processing is wanted |
| PostgreSQL business RPCs | Initially retain; later move into Java transactions only if full business-logic ownership in Java is desired |
| Error/security/logging/config | Central exception mapping, environment/secret configuration, request IDs/structured logs, health/readiness, HTTP/CORS rules |
| Tests/deployment | Contract, integration and concurrency tests; Java build/container and chosen hosting pipeline |

Auth login/signup is currently performed by Supabase directly, so there is no Express password authentication service to port. Storage upload and map rendering are likewise not Express endpoints.

### 6.2 Recommended Java module design

```text
com.sharemeal
  config/          security, CORS, data sources, JSON, HTTP clients
  security/        authenticated actor, role lookup, ownership helpers
  account/         controllers, DTOs, profile registration/preferences
  donation/        controllers, service, repositories, geo queries
  request/         controllers, transactional decisions
  pickup/          controllers, transactional collection/cancellation
  notification/    inbox, transactional records, delivery state
  integration/     Supabase Auth verification, Expo Push adapter
  common/          errors, cursor/date validation, observability
```

Use a supported Spring Boot release with a supported Java LTS runtime (Java 21 is a reasonable baseline; confirm compatibility when implementation begins), Spring Web/MVC, Spring Security OAuth2 Resource Server, Bean Validation, PostgreSQL JDBC and connection pooling. Prefer explicit JDBC/JdbcClient or a SQL-oriented repository for PostGIS/RPCs and existing relational projections; JPA is optional. If JPA is selected, explicitly map PostgreSQL enums, UUIDs, geography and pessimistic locks rather than letting schema generation rewrite existing tables. Use Flyway/Liquibase with a reviewed baseline, not automatic `ddl-auto=update` against existing Supabase tables.

Keep API DTOs separate from persistence records. Preserve snake_case fields, nested organization/pickup data and error/status behavior during cutover. Add versioned contracts before changing exposed `*` projections. Public liveness can remain compatible; readiness should independently check dependencies without leaking details.

### 6.3 Authentication compatibility

Spring Security supports JWT resource-server issuer, JWK-set and audience validation; see [official Spring Security JWT reference](https://docs.spring.io/spring-security/reference/7.0/servlet/oauth2/resource-server/jwt.html), consulted through Context7 for this proposal. This reference establishes framework capability, not the current Supabase project's signing settings.

Verify actual Supabase issuer/audience/signing algorithm and key configuration before choosing a decoder. For asymmetric signing, use the project's documented JWKS and validate signature, issuer, audience and times; do not assume discovery works without checking. Legacy symmetric signing needs an explicitly compatible strategy or continued remote Auth `getUser` verification. Never confuse an anon/service API key with a JWT verification key.

Preserve verified subject UUID and look up donor/NGO role in `app_users`. Do not map JWT database role `authenticated` or editable `preferred_role` metadata directly into application authorities. Continue permitting authenticated-but-unregistered users to call registration and me. Local JWT verification reduces a network round trip but changes revocation/user-disable freshness compared with current per-request Supabase Auth calls; decide that policy explicitly. Keep existing mobile sessions valid through API host changes.

### 6.4 Database access options and SQL migration

**Compatibility first:** Java can call the same restricted PostgREST RPCs and queries server-side with protected service credentials, retaining current transaction guarantees. This minimizes simultaneous behavioral changes and does not require a Supabase Java SDK. An HTTP adapter can preserve existing RPC contracts.

**Long-term recommendation:** Java connects to the same Supabase PostgreSQL database through provider-supported TLS connection/pooler configuration, using a dedicated least-privilege backend database role. Service-role API credentials are not PostgreSQL passwords. Validate network/IP support, pooler mode, prepared-statement compatibility and connection budgets. Application/JDBC SQL still needs explicit ownership; RLS does not become end-user-aware automatically on a shared connection.

Business functions can remain database functions while Java handles HTTP, or later move to Java `@Transactional` services. Moving them requires reproducing donation-first locking, registration advisory lock semantics, duplicate handling, all side effects and notification rollback. Geography triggers, spatial indexes and constraints are sensible to retain near the data. Preserve PostGIS `geography` meter-based calculations and longitude/latitude order; do not substitute planar degree-distance arithmetic.

If Java takes over inbox creation, the existing guarded triggers must not also create duplicates. Either keep calling RPCs with their flag, deliberately set equivalent transaction-local flag, or retire/replace notification triggers in an independently reviewed database migration. A Java rewrite issuing ordinary INSERTs today would bypass guarded notification creation. Do not run the old migration runner after a new ownership model without reviewing its function replacements and privileges.

### 6.5 Frontend changes required

With compatible API behavior, changes can be narrow:

1. Point `EXPO_PUBLIC_API_URL` to Java deployment or retain existing public API hostname through routing. Rebuild/re-export affected clients because public Expo configuration is bundled.
2. Preserve `/api` paths, JSON wrappers, snake_case, HTTP 404 registration meaning, 401/403/409 errors and 15-second timeout expectations. Keep the Axios bearer interceptor and Supabase Auth session code.
3. Match nested relation objects/arrays, nullable schedules, geography omissions/serialization and numeric coordinate handling. Introduce shared/generated TypeScript contracts during a separately scoped implementation.
4. Keep Storage upload/public URLs and Auth project configuration if Supabase remains. No navigation or role-screen rewrite is inherently required.
5. Preserve Android token endpoint, channel, Expo payload and auth-safe notification routing. Keep inbox pagination/read semantics. Decide separately whether multi-device tokens are needed.
6. Validate mobile/network ambiguous-create reconciliation under new response latency; consider explicit idempotency keys as a deliberate API enhancement rather than silently assuming current protection is sufficient.
7. Verify web CORS, native HTTPS trust, deep links, existing sessions, email-confirmation behavior, device location and uploaded image accessibility against new deployment.

### 6.6 What should remain with Supabase

| Capability | Recommendation |
| --- | --- |
| PostgreSQL application data | Retain initially, avoiding simultaneous database and backend replacement |
| PostGIS/indexes/geography triggers | Retain; use native spatial queries through Java repositories or RPCs |
| Supabase Auth | Retain identity, email/password, token issuance and refresh; Java verifies access tokens |
| Supabase Storage `food_images` | Retain existing uploads/public URLs and folder policies; evaluate storage improvements separately |
| Constraints/RLS/grants | Retain and refine deliberately for Java database role; do not broadly grant client table access |
| Transactional workflow RPCs | Retain during compatibility phase; optional later port of business rules to Java |
| Realtime | Nothing to migrate: no current app subscriptions; do not add as an assumed requirement |

Firebase/FCM, Expo/EAS, native maps and OpenStreetMap remain external services rather than moving into Supabase or Java.

### 6.7 Compatibility risks and explicit decisions

These findings describe existing semantics and migration hazards, not a claim that the currently working application has failed.

| Finding / risk | Evidence | Migration implication |
| --- | --- | --- |
| Business logic concentrated in SQL | Migrations 003/005 | Porting controllers alone does not relocate workflows; preserve or deliberately replace functions |
| Races and partial writes | Donation FOR UPDATE and rollback tests | Java needs real PostgreSQL multi-connection concurrency tests and same lock order |
| Role trust boundary | middleware/auth.js; AuthContext | Use DB application role, not client metadata/platform role claim |
| Privileged backend access | lib/supabase.js; RLS/grants | JDBC/shared service identity still requires owner filtering; use least privilege |
| Notification flag coupling | record_food_notification and RPC set_config | Ordinary Java SQL may silently omit inbox messages; double implementations can duplicate them |
| Lazy automatic expiry | expiry.js; expire_old_donations | Preserve compatibility first; any scheduler changes timing and notification expectations |
| Automatic expiry skips inbox trigger | No notification flag in expiry function | Decide whether future behavior should notify; do not describe current behavior as guaranteed expiry alerts |
| Claimed food not auto-expired; complete lacks expiry check | change_food_workflow; expiry function | Clarify food safety/product policy before introducing stricter behavior |
| Same NGO cannot re-request after rejection/cancel | UNIQUE(donation_id,ngo_id); detail hasRequested | Reopened listing serves other NGOs; changing retry eligibility requires schema/workflow/UI design |
| No new-food broadcast on reopening | Food notification trigger AFTER INSERT only | Preserve or explicitly enhance notification policy |
| No admin or NGO verification role | user_role enum; routes/screens | Avoid inventing admin migration scope from older SRS |
| Sparse declarative business checks | schema.sql | Direct Java writes need equivalent validation; strengthen constraints only after data audit |
| Timestamp compatibility | Migration 001; utils/time.ts | Use Instant/OffsetDateTime and UTC; preserve microsecond cursor precision and timezone semantics |
| PostGIS mapping and raw geography | schema, nearby 004, select('*') | Preserve geography meters/SRID/order; define response projection rather than exposing driver-specific objects |
| PostgREST nested joins | routes/donations,requests,pickups | Java DTOs must preserve embedded response structure and privacy scope |
| Unbounded lists | donations/request/pickup GET routes | Match behavior initially; pagination is a future contract change, not assumed current behavior |
| Image URL validation and orphan files | uploadImage; donation POST | Preserve URL compatibility; cleanup/content limits are separate improvements |
| Push retries are activity-driven | push-notifications.js | Do not promise guaranteed delivery; preserve state/attempt semantics or approve an outbox worker change |
| One token per account | app_users.expo_push_token | Multiple devices overwrite token; dedicated device table is optional future scope |
| Token verification strategy changes | getUser(token) per request | Local JWT validation changes dependency latency/revocation semantics; inspect signing setup |
| Error inconsistencies | routes + workflowError | Compatibility tests must cover status/envelope differences before standardization |
| CORS/logging/config differ by host | cors(), Morgan, Vercel | Configure Java origins, timeouts, proxy headers and secret-safe structured logs deliberately |
| Deployment and schema versions | Historical SQL duplicates; no migration ledger | Baseline live schema before Flyway/Liquibase; protect backwards compatibility during rollout |
| Existing 15-second client timeout | services/api.ts | Cold start + Auth/database + awaited push can exceed mobile budget; measure and tune |

Schema also lacks automatic Auth-account/app-profile deletion linkage and image cleanup. A move to AWS RDS would require PostGIS, data/enum/function/trigger/grant migration, backup/cutover planning and continued access from Supabase Auth/Storage integrations. It is unnecessary for the first Java migration.

### 6.8 Deployment recommendations, including AWS

No workload, cost ceiling, region or availability target was specified; choices below are options, not deployed resources or fixed cost estimates.

| Option | Suitable use / tradeoff |
| --- | --- |
| **AWS App Runner + Supabase** | Managed Java container API with HTTPS/autoscaling and modest operational burden; validate region, egress/pooling and supported service configuration before selection |
| **AWS ECS Fargate + ALB + Supabase** | Strong production option when explicit networking, scaling, health checks and worker control matter; more setup and baseline infrastructure than a single managed service |
| AWS Elastic Beanstalk | Managed Java/container environment with traditional EC2 operations model; viable for teams familiar with it |
| AWS Lambda + API Gateway | Possible with a suitable Java adapter; cold starts, connection limits and request/push latency require measurement; not the simplest default for this long-lived MVC proposal |
| EC2 container/service | Maximum control; team owns patching, process supervision, TLS/restarts and capacity |
| Render / Railway / Google Cloud Run / Azure Container Apps | Managed container alternatives; assess region, cold starts, database connectivity, availability and cost for actual workload |

Recommended initial choice: managed container hosting (App Runner for simpler AWS operation, or ECS Fargate when networking/operations requirements justify it), continuing Supabase services. Use a region close to the existing Supabase database after confirming its region.

For AWS production planning: private image registry/ECR, secret delivery through Secrets Manager or Parameter Store, CloudWatch logs/metrics, TLS endpoint/custom API domain, bounded PostgreSQL connection pools, readiness/liveness checks and deployment rollback. ECS typically adds ALB and VPC/network configuration. These are proposed infrastructure components, not existing repository configuration. Add SQS/outbox worker only if stronger push delivery is wanted; current design intentionally has no worker. Avoid adopting EKS for this scope without a demonstrated requirement.

Vercel configuration currently targets a Node function and cannot be reused unchanged as a Java runtime deployment. Keep public API domain stable through explicit routing/domain changes if practical; do not assume Vercel automatically hosts the Spring JAR.

### 6.9 Proposed migration sequence and acceptance gates

1. **Capture contracts and live schema:** read-only catalog inventory, signing/policy/config confirmation, baseline data/permissions and current API responses. Preserve the working system and backup/rollback procedures.
2. **Build Java compatibility API in a separate implementation task:** same Auth/Storage project, same endpoints/DTOs and existing RPCs initially. Use isolated test data/environment; do not shadow business mutations into production.
3. **Prove parity:** donor/NGO/incomplete-profile auth, every endpoint/error, ownership, nearby geography, upload URL, inbox/cursor, concurrent request/approval/cancel/expiry, transaction failure, tokens and push failure/recovery.
4. **Deploy alongside Express:** validate health, latency, cold starts, connection budget, web/native clients and existing sessions; cut over with a controlled API configuration/domain switch and rollback path.
5. **Optionally relocate SQL business logic:** one coherent transactional boundary at a time; reconcile notification triggers and grants; retain constraints and real concurrency verification.
6. **Retire Express only after parity and operational checks:** retain deployment rollback while older mobile clients are still in use. Any scheduler, idempotency, device-table or policy enhancement should be separately scoped and reviewed.

No duration, staffing estimate, completed migration work or future release commitment is inferred by this sequence.

## 7. Architecture diagrams

Mermaid diagrams are embedded for repository Markdown viewers. Solid current diagrams describe source-verified connections; deployment/database/app operation additionally has owner confirmation. Proposed diagram is explicitly future design.

### 7.1 Current system architecture

```mermaid
flowchart LR
    U[Donor or NGO] --> RN[Expo React Native app\nAndroid / iOS / static web]
    RN -->|Business JSON + bearer token| API[Deployed Express 5 API\nVercel Node function]
    RN -->|Signup / password login / refresh| AUTH[Supabase Auth]
    RN -->|Image bytes / public URL| STORAGE[Supabase Storage\nfood_images]
    API -->|getUser token verification| AUTH
    API -->|Service-role queries / RPCs\nSupabase PostgREST| DB[(Supabase PostgreSQL\nPostGIS + workflows + triggers)]
    API -->|Await bounded push attempt| EXPO[Expo Push API]
    EXPO --> FCM[FCM Android delivery]
    FCM --> RN
    RN --> MAPS[Native Google Maps\nExpo Location / geocoding]
    RN --> OSM[Web Leaflet / OpenStreetMap tiles]
    EAS[Expo EAS builds + FCM credentials] -.-> RN
    AUTH -.->|User UUID linked by application\nno declared app_users FK| DB
```

### 7.2 Request and response flow

```mermaid
sequenceDiagram
    actor NGO
    participant UI as React Native screen
    participant HTTP as Axios + session interceptor
    participant API as Express API
    participant Auth as Supabase Auth
    participant DB as Supabase PostgREST / PostgreSQL
    participant Push as Expo Push API
    NGO->>UI: Request pickup
    UI->>HTTP: requestsService.create(donation_id)
    HTTP->>HTTP: Read session; add bearer token
    HTTP->>API: POST /api/requests
    API->>Auth: getUser(access token)
    Auth-->>API: Verified identity
    API->>DB: Read app_users role
    DB-->>API: NGO role
    API->>API: Validate role and UUID
    API->>DB: change_food_workflow(request, donation, verified user)
    DB->>DB: Lock donation; check expiry/uniqueness
    DB->>DB: Insert request + update donation + inbox trigger
    DB-->>API: Commit and return request
    API->>DB: Claim eligible notification delivery
    API->>Push: Push batch, timeout 8 seconds
    Push-->>API: Ticket or failure
    API->>DB: Save delivery state
    API-->>HTTP: 201 with request; push failure is contained
    HTTP-->>UI: Request data
    UI->>HTTP: Reload detail
    Note over API,DB: Workflow errors roll back; map SQLSTATE to HTTP
```

### 7.3 Authentication and registration flow

```mermaid
sequenceDiagram
    actor User
    participant App as RN app / AuthContext
    participant SA as Supabase Auth
    participant Cache as AsyncStorage
    participant API as Express API
    participant DB as Supabase PostgreSQL
    User->>App: Choose donor/NGO; signup or login
    App->>SA: signUp or signInWithPassword
    alt Confirmation required on signup
        SA-->>App: No session
        App-->>User: Confirm email, return and sign in
    else Session issued
        SA-->>App: Access/refresh session
        App->>Cache: SDK persists session
        App->>API: GET /api/auth/me + bearer
        API->>SA: getUser(token)
        SA-->>API: Verified user
        API->>DB: Read base role and organization
        alt Missing base profile
            API-->>App: 404
            App-->>User: Organization registration form
            App->>API: POST /api/auth/register + bearer + fields
            API->>DB: register_food_profile(verified identity)
            DB-->>API: Atomic account + profile commit
            API-->>App: success, userId, role
            App->>API: Reload me
        else Existing profile
            API-->>App: user, profile, registrationComplete
        end
        App->>Cache: Cache presentation state
        App-->>User: Correct role dashboard
    end
    Note over App,SA: SDK refreshes session; local sign-out clears local auth
    Note over API,DB: Application role comes from app_users, not selected route
```

### 7.4 Database entity relationships

This diagram shows declared application FKs. Supabase Auth identity uses the same UUID by convention and is intentionally omitted as a declared relationship. Full column/nullable/default details are in section 4.2.

```mermaid
erDiagram
    APP_USERS ||--o| DONORS : "user_id PK/FK"
    APP_USERS ||--o| NGOS : "user_id PK/FK"
    APP_USERS ||--o{ NOTIFICATIONS : "user_id"
    DONORS ||--o{ FOOD_DONATIONS : "donor_id"
    FOOD_DONATIONS ||--o{ PICKUP_REQUESTS : "donation_id"
    NGOS ||--o{ PICKUP_REQUESTS : "ngo_id"
    PICKUP_REQUESTS ||--o| PICKUPS : "unique request_id"
    FOOD_DONATIONS o|--o{ NOTIFICATIONS : "nullable donation_id"
    PICKUP_REQUESTS o|--o{ NOTIFICATIONS : "nullable request_id"
    APP_USERS {
        uuid id PK
        user_role role
        varchar email UK
        varchar phone
        varchar expo_push_token
        timestamptz created_at
    }
    DONORS {
        uuid user_id PK,FK
        varchar organization_name
        text address
        decimal latitude
        decimal longitude
        geography location
    }
    NGOS {
        uuid user_id PK,FK
        varchar ngo_name
        varchar registration_number UK
        text address
        decimal latitude
        decimal longitude
        geography location
        int notification_radius_km
    }
    FOOD_DONATIONS {
        uuid id PK
        uuid donor_id FK
        text food_type
        varchar quantity
        text address
        text image_path
        decimal latitude
        decimal longitude
        geography location
        timestamptz expiry_time
        donation_status status
        timestamptz created_at
    }
    PICKUP_REQUESTS {
        uuid id PK
        uuid donation_id FK
        uuid ngo_id FK
        request_status status
        timestamptz request_time
    }
    PICKUPS {
        uuid id PK
        uuid request_id FK,UK
        timestamptz scheduled_time
        pickup_status status
        timestamptz completed_at
    }
    NOTIFICATIONS {
        uuid id PK
        uuid user_id FK
        varchar title
        text message
        boolean is_read
        timestamptz created_at
        uuid donation_id FK
        uuid request_id FK
        text push_status
        int push_attempts
        text push_ticket_id
        text push_token
        text push_error
        timestamptz push_updated_at
    }
```

### 7.5 Proposed Spring Boot architecture

```mermaid
flowchart LR
    RN[Existing Expo React Native app] -->|Same JSON paths + bearer token| EDGE[HTTPS API endpoint\nAWS managed container ingress]
    EDGE --> JAVA[Spring Boot modular monolith\nMVC + Security + validated DTOs]
    JAVA --> ACCOUNT[Account / donation / request / pickup services]
    JAVA --> INBOX[Inbox + Expo delivery services]
    JAVA -->|JWT verification or remote Auth verification\nrole loaded separately| AUTH[Retained Supabase Auth]
    RN -->|Unchanged sessions| AUTH
    RN -->|Unchanged uploads / URLs| STORAGE[Retained Supabase Storage]
    ACCOUNT -->|Phase 1: retain restricted RPCs\nLater: reviewed Java transactions| DB[(Retained Supabase PostgreSQL\nPostGIS + constraints + geography triggers)]
    INBOX -->|Atomic inbox / delivery records| DB
    INBOX --> PUSH[Expo Push API]
    PUSH --> FCM[FCM Android]
    FCM --> RN
    HOST[AWS App Runner or ECS Fargate\nproposed options] -.-> JAVA
    OPS[Secrets + logs + health + rollback\nproposed operational setup] -.-> JAVA
    RN --> MAPS[Existing native maps / web Leaflet]
```

## 8. Evidence index and outstanding external details

Primary evidence paths:

- Frontend framework/config: `share-meal/package.json`, `package-lock.json`, `app.json`, `app.config.js`, `eas.json`, `tsconfig.json`, `eslint.config.js`.
- Navigation/screens: `share-meal/app/_layout.tsx` and all auth/donor/NGO/shared routes catalogued in section 2.2.
- Sessions/API/storage: `share-meal/context/AuthContext.tsx`, `lib/supabase.ts`, `lib/notifications.ts`, `constants/config.ts`, `services/*.ts`.
- Maps/time/UI: `share-meal/components/`, `hooks/`, `utils/`, `constants/theme.ts`, `DESIGN.md`.
- HTTP/auth/business dispatch: `backend/api/index.js`, `middleware/auth.js`, `routes/auth.js`, `donations.js`, `requests.js`, `pickups.js`, `notifications.js`, `lib/*.js`.
- Schema/security/workflows: `share-meal/schema.sql`, all five numbered migrations, `backend/scripts/migrations.sql`, `backend/scripts/migrate.js`.
- Deployment/history/tests: `backend/vercel.json`, app/root ignore files, both READMEs, `VERIFICATION.md`, `backend/tests/`, local generated metadata/APK presence.
- Proposed JWT capability: official Spring Security reference linked in section 6.3; no external documentation is used to assert unobserved current project settings.

Details to confirm before implementation—not blockers to this documentation or claims against current operation—include exact deployed commit, live catalog drift beyond checked-in SQL, Supabase signing/confirmation/backup/region settings, runtime connection limits, public web hosting, store distribution state and desired migration workload/SLO/budget. Owner-confirmed deployed backend, connected Supabase and working RN app remain the current operational baseline.

## 9. Implemented Java compatibility backend

Implementation date: 2026-12-04. This section supersedes the future-only implementation status in the original audit above. Sections 1–8 retain the Express baseline and migration recommendation history; optional JDBC/JPA/local-JWT/business-logic relocation proposals there were **not** adopted in this compatibility migration.

### 9.1 Deployment status and preserved boundary

`backend-java/` now contains an implemented Spring Boot replacement for all 19 REST operations. The executable JAR builds and local automated verification passes. **Express on Vercel remains the deployed backend.** No frontend source/API configuration, Supabase schema, records, Auth/Storage settings, PostGIS, functions, triggers, RLS or grants were changed. No production traffic moved, cloud resources provisioned, migrations executed against Supabase, or live fixtures created. The excluded directories remain excluded. Unrelated existing untracked work was preserved.

The intended cutover remains one frontend environment change: `EXPO_PUBLIC_API_URL=https://<java-api-host>`, followed by rebuilding/releasing affected applications after deployment verification and explicit cutover authorization. Existing service wrappers add `/api`; the configured host must not add it again. The old Express backend remains available for rollback, using the same database and sessions.

### 9.2 Java framework and module structure

Java 21 LTS; Spring Boot **4.2.0**; Spring MVC, Security, Jakarta Bean Validation, Jackson 3, RestClient, Actuator; springdoc **3.2.1**; official Maven Wrapper **3.3.4** with Maven **3.9.11**. Versions were verified against official [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html), [springdoc documentation](https://springdoc.org/) and Maven Central. No Hibernate, JPA, JDBC, Flyway or Liquibase dependency was introduced.

| Package under `com.sharemeal` | Implemented responsibility |
| --- | --- |
| `config` | Validated environment, MVC/security/CORS, request parsing/size/correlation, liveness/readiness, development OpenAPI |
| `security` | Remote bearer verification and authenticated actor with authoritative application role |
| `account` | Registration, me, radius and token controllers/services/input/output DTOs |
| `donation` | Creation, own/nearby list, detail authorization/projections and manual expiry |
| `request` | NGO requests/history and donor approval/rejection dispatch |
| `pickup` | Owned pickup lists and participant complete/cancel dispatch |
| `notification` | Inbox/read/cursor contracts and activity-driven push delivery |
| `integration.supabase` | Reusable fixed-origin Auth/PostgREST HTTP gateway and SQLSTATE parsing |
| `integration.expo` | Fixed Expo Push HTTP endpoint, bounded timeout and response handling |
| `common.validation`, `common.exception` | Legacy-compatible JSON value validation and centralized error responses |

Controllers use constructor-injected services/gateways and request/response DTOs. Input fields retain JSON values until legacy validation so missing/null distinctions and numeric-string coordinates survive. Response wrappers retain raw Supabase JSON records instead of transforming geography, timestamps, nested relation object/array structure or nullable/numeric columns. Source contract and endpoint-specific error/status behavior remain those in section 3.3; `backend-java/API_COMPATIBILITY.md` maps every operation to its implementation/test coverage.

### 9.3 Authentication and authorization

`security/BearerFilter.java` validates case-insensitive Bearer syntax and verifies each token through `GET /auth/v1/user`. It obtains verified UUID/email and queries `app_users.role` separately. Rejected identity is 401; unavailable identity verification or profile lookup is 503. Authenticated unregistered users can register and receive the existing me 404. Application roles never come from client actor IDs, `preferred_role` metadata or JWT platform role claims. Services retain role/owner read filters; SQL RPCs retain authoritative mutation ownership and registered-role immutability.

Spring Security uses stateless authentication, disabled session/request caching/form/basic/cookie login and disabled CSRF for the bearer-only API. CORS allows existing native/web clients without credentials/cookies. No password login, signup or refresh endpoints were added. React Native continues managing Supabase Auth directly.

The integration has two separate HTTP clients: identity requests carry the user bearer token and API key; privileged database requests always carry the service bearer/API key. User tokens never replace the privileged client's authorization. Fixed relative path validation and disabled redirects prevent privileged requests from being redirected to arbitrary external hosts. Expo uses its own client without Supabase headers.

### 9.4 Database and lifecycle

All seven application tables remain in Supabase. Java queries PostgREST with existing filters, ordering, projections and return-representation semantics. It calls only the existing registration/create/workflow/expiry/nearby RPCs. `get_nearby_ngos`, trigger functions, Storage and realtime configuration remain untouched; no new runtime call to that helper was added.

SQL remains responsible for advisory/row locks, duplicate prevention, approval and competitor rejection, manual/automatic expiry, completion, cancellation/reopening, rollback and transactional notification creation. Java does not duplicate those transitions or set a different notification policy. Lazy expiry remains on donation list/detail and NGO history. PostGIS retains meter-based geography/radius filtering and kilometer distance ordering. Direct detail/request eligibility remains independent of discovery radius; completion does not introduce a stricter expiry rule.

### 9.5 Inbox and push

Inbox retains owner scoping, the exact seven-field public projection, descending timestamp/ID ordering, pages of 50, base64url JSON cursors and original timestamp precision/offset. Push delivery internals remain excluded. Mark-one and mark-all match existing ownership/error behavior.

`PushDeliveryService` ports the Express delivery lifecycle: scoped recovery of sending rows older than five minutes; pending/failed selection below three attempts; maximum 100 records; optimistic claim matching status and previous attempt count; token snapshot; skipped invalid/missing tokens; Expo tickets/errors; conditional `DeviceNotRegistered` cleanup that preserves rotated tokens. Payload retains `/notifications`, `notificationId`, `donationId`, default sound and Android channel `share-meal`. Expo response timeout is eight seconds. Failure isolation preserves successful business responses/inbox records. No cron, worker, queue, receipt poller or Firebase Admin replacement was added. Activity-driven retry and crash-related external duplicate-delivery risks remain.

### 9.6 Configuration, operations and packaging

`application.yml` supports existing `SUPABASE_URL`, `SUPABASE_SERVICE_KEY`, `PORT` and `SPRING_PROFILES_ACTIVE`, validates required settings at startup, and exposes only detail-free Actuator health. Dev enables Swagger/OpenAPI; production/default profiles disable them. Public `/api/health` remains independent liveness with UTC ISO timestamp. Separate `/actuator/health/liveness` reports process state; readiness checks PostgREST access with a zero-row read and Supabase Auth health. Readiness never performs lazy expiry or mutations.

Structured console logs include safe bounded correlation IDs and method/status/duration; they omit request bodies, tokens, query strings and downstream exception messages. JSON parsing rejects malformed/non-object mutation bodies, supports bodyless mutations and enforces 10 MiB for fixed-length/chunked requests. Errors use the existing JSON envelope, including unknown routes.

Deployment artifacts are independent of Vercel: executable `target/application.jar`, multi-stage Java 21 Dockerfile, runtime/build ignore files, EB Java SE Procfile, port 5000/readiness settings, nginx body limit/JSON 413 handling and a Windows-compatible ZIP packaging script. Packaging was checked to include dot-directories with Linux-compatible forward-slash ZIP paths. GitHub Actions builds/tests Java, retained Node regressions and frontend lint/typecheck. No AWS provisioning/deployment was performed.

### 9.7 Verification evidence and remaining acceptance gates

Completed locally:

- Maven Wrapper `verify`: **97 Java tests passed**, zero failures/errors/skips; executable JAR produced.
- All 19 operations exercised in MockMvc; auth/role/unregistered/error/ownership/projection/cursor/validation regressions included.
- Real RestClient HTTP tests use local Supabase doubles and mock Expo transport, verifying headers, URI encoding, error parsing and credential separation.
- Actual embedded Java HTTP server tests verify requests, readiness outage, health/liveness, OpenAPI, chunked size limit and existing frontend transport/wrappers unchanged.
- Push state/retry/token-rotation/concurrent-claim tests passed against isolated stateful doubles.
- Existing `npm --prefix backend test`: **29 regressions passed**, including retained PGlite SQL workflow/rollback/trigger/permission tests.
- Existing frontend lint and TypeScript typecheck passed.
- Windows EB packaging and ZIP entry layout verified; new Node integration scripts passed syntax checks.

JUnit Jupiter 5.14.1 is pinned as requested. Framework 7.1's JUnit extension requires JUnit 6; tests instead use ordinary JUnit 5 lifecycle methods to start Spring contexts and configure MockMvc, retaining latest Boot without claiming extension compatibility.

**Not performed:** real Supabase/PostGIS round trips or concurrent SQL verification, Docker image build/runtime (daemon unavailable), AWS/cloud/TLS deployment, real devices/Expo-FCM receipts, staging load/latency tests, and production catalog drift inspection. An extra standalone packaged-JAR process launch was rejected by automatic approval review (`blocked by policy`); the packaged JAR exists and embedded-server HTTP tests passed, but that separate smoke test is not claimed.

`backend-java/tests/isolated-supabase.cjs` supplies opt-in real integration/concurrent-approval verification against an explicitly selected, already-prepared, separate test project. It does not apply schema scripts, load production credentials or run automatically. No test-project credentials were supplied, so it was not executed. Retained PGlite POINT/shim tests and concurrent in-memory claim tests are not substitutes for real PostGIS/multi-connection verification.

Remaining risks before cutover: confirm live schema/grants match the audit; run isolated workflow/spatial/concurrency checks; verify target platform startup/proxy/secret configuration and actual mobile/web Auth/Storage/maps/push behavior; measure the existing 15-second client budget against remote Auth + PostgREST + awaited push. Deployment and cutover are separate authorization gates.

### 9.8 Implemented replacement architecture

```mermaid
flowchart LR
    APP[Unchanged Expo SDK 54 app] -->|Current production API| EXPRESS[Existing Vercel Express backend]
    APP -.->|Authorized future API host cutover only| JAVA[Implemented Java 21 / Spring Boot API]
    JAVA --> AUTHCLIENT[Separate remote Auth verifier]
    JAVA --> GATEWAY[Privileged fixed-origin PostgREST gateway]
    AUTHCLIENT --> AUTH[Existing Supabase Auth]
    APP -->|Unchanged sessions| AUTH
    APP -->|Unchanged image upload| STORAGE[Existing food_images Storage]
    GATEWAY --> DB[(Existing Supabase PostgreSQL / PostGIS)]
    DB --> RPC[Existing atomic RPCs / triggers / RLS / grants]
    JAVA --> PUSH[Scoped inbox / claim / Expo delivery]
    PUSH --> GATEWAY
    PUSH --> EXPO[Existing Expo Push API / FCM]
    EXPRESS --> DB
    OPS[Docker / EB artifacts prepared; not deployed] -.-> JAVA
```

Detailed setup, command sequences, endpoint matrix and rollback: `backend-java/README.md`, `backend-java/DEPLOYMENT.md`, `backend-java/API_COMPATIBILITY.md`.
