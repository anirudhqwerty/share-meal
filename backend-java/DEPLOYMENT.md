# Deployment and rollback

No infrastructure has been provisioned and no production traffic moved. The existing Express deployment remains the rollback target. These commands prepare or deploy Java only when the deployment environment is authorized and configured.

## Build and run the executable JAR

Use Java 21. From `backend-java/`:

```powershell
.\mvnw.cmd -B verify
$env:PORT = '3000'
$env:SPRING_PROFILES_ACTIVE = 'prod'
java -jar target/application.jar
```

Inject `SUPABASE_URL` and `SUPABASE_SERVICE_KEY` through a trusted environment/secret store before starting. Do not pass credentials as Java arguments or commit `.env`. No direct database password is needed. No DDL, migration runner, JDBC or schema initialization runs.

Use HTTPS ingress and a region near Supabase. Preserve the 15-second mobile request budget when measuring remote Auth + PostgREST + awaited push latency. Each outgoing Supabase/Expo call has an eight-second response timeout and three-second connect timeout; sequential calls and push claims can exceed the mobile budget, as with the current API. Measure this before cutover. API success must not depend on Expo being available.

## Docker-compatible hosting

```powershell
docker build -t share-meal-java:1.0.0 .
docker run --rm --name share-meal-java -p 8080:8080 --env-file .env -e SPRING_PROFILES_ACTIVE=prod share-meal-java:1.0.0
```

The ignored `.env` must contain real server settings, never public frontend keys. Docker image build receives no credentials: build/tests use isolated doubles. Multi-stage build runs Maven tests and copies only the executable JAR into a Java 21 JRE image, running as an unprivileged user. Runtime port defaults to 8080 in this image. On managed platforms inject secrets without an `.env` file.

Configure container liveness at `/actuator/health/liveness` and readiness at `/actuator/health/readiness`; leave a sufficient startup grace period. Do not use database readiness to restart a healthy process during a Supabase outage. No Docker `HEALTHCHECK` installs extra curl packages; use platform probes. App Runner, ECS Fargate, Cloud Run or another Java 21 container host can run the image independently of Vercel. Container infrastructure, TLS, autoscaling and secret-store IAM are environment responsibilities, not provisioned by this repository.

The Docker daemon was unavailable during local verification; image build/runtime and cloud deployment remain unperformed checks.

## AWS Elastic Beanstalk Java SE

Use an Amazon Linux 2023 Java SE/Corretto **21** platform, not the Tomcat WAR platform. The executable JAR embeds its own Tomcat. The [official Java SE platform guide](https://docs.aws.amazon.com/elasticbeanstalk/latest/dg/java-se-platform.html), [Procfile documentation](https://docs.aws.amazon.com/elasticbeanstalk/latest/dg/java-se-procfile.html), and [proxy configuration](https://docs.aws.amazon.com/elasticbeanstalk/latest/dg/platforms-linux-extend.proxy.html) describe bundle/start/port handling.

Included configuration:

- `Procfile`: `web: java -jar application.jar`.
- `.ebextensions/01-java.config`: `PORT=5000`, `SPRING_PROFILES_ACTIVE=prod`, nginx proxy and process readiness path.
- `.platform/nginx/conf.d/body-size.conf`: 10 MB ingress body limit; `.platform/nginx/conf.d/elasticbeanstalk/json-errors.conf` preserves the JSON 413 envelope for nginx body-limit rejection.

Set the existing Supabase project URL and service credential through the environment's trusted secret configuration (prefer a Secrets Manager/SSM-backed property where supported). Keep secrets out of source bundles. Give the environment instance role only the secret permissions needed. Configure HTTPS with an appropriate certificate/load balancer before public app testing. Choose instance sizes, region and scaling only after cost/operations approval.

Build and package on Windows:

```powershell
.\mvnw.cmd -B verify
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/package-eb.ps1
```

The packaging script prints a unique ZIP path under `target/` containing `application.jar`, `Procfile`, `.ebextensions` and `.platform` at archive root, including dot-directories. It does not package source, tests, `.env` or credentials, and does not delete previous artifacts. Linux alternative:

```sh
./mvnw -B verify
mkdir -p target/eb-bundle
cp target/application.jar Procfile target/eb-bundle/
cp -R .ebextensions .platform target/eb-bundle/
(cd target/eb-bundle && zip -r ../share-meal-java.zip application.jar Procfile .ebextensions .platform)
```

For an **already authorized existing** EB application/environment and artifact bucket, set non-secret variables to actual names, then deploy the packaged ZIP:

```powershell
$bundle = (Get-ChildItem target/share-meal-java-*.zip | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
$version = 'share-meal-java-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
# Set $bucket, $application and $environment to approved existing resources first.
aws s3 cp $bundle "s3://$bucket/$version.zip"
aws elasticbeanstalk create-application-version --application-name $application --version-label $version --source-bundle "S3Bucket=$bucket,S3Key=$version.zip"
aws elasticbeanstalk update-environment --environment-name $environment --version-label $version
```

Do not run environment creation or production updates without authorization. No AWS CLI command above was executed. Platform/ALB health behavior, nginx config, secret injection and cloud startup must be tested in staging.

## Verification before frontend cutover

1. Run the local build and regression checks in `API_COMPATIBILITY.md`.
2. Run the opt-in real Supabase/PostGIS/concurrency checks against a dedicated test project. Do not reuse `backend/tests/live-fixtures.js` against production.
3. Deploy Java to its separate staging HTTPS host. Check public health, liveness, readiness, all API contracts and CORS. Verify logs omit secrets and tracing IDs survive ingress.
4. On native and web staging builds, verify existing sessions, register/me behavior, donor/NGO navigation and ownership, discovery distance/order, lifecycle, image URLs/uploads, maps/location and inbox/push with actual devices. Verify existing sessions remain valid because Auth project is unchanged.
5. Measure latency under concurrent traffic and push batches. Verify permissions/RPC definitions on the intended Supabase project match the audited schema, using read-only checks. No schema migration is needed.

Only after these checks and explicit cutover authorization, change **only** `EXPO_PUBLIC_API_URL` to `https://<java-api-host>` in the affected frontend build environment and rebuild the app/web bundle. Do not add `/api`. Do not edit Axios, AuthContext, service wrappers, Supabase/Auth/Storage configuration, Maps/Firebase/EAS settings or app identifiers.

No production frontend environment was changed during this migration.

## Rollback

Keep Vercel Express, its settings and existing source available. Restore the prior `EXPO_PUBLIC_API_URL` host (`https://share-meal-six.vercel.app`, as recorded in the audit) through the same controlled build/release process. Already-installed clients embed the API host; rebuilding/releasing or an independently authorized stable-domain routing change is required. An environment-file change alone does not instantly redirect installed apps.

For Java deployment rollback, select the previously healthy EB application version/container image. Avoid deleting records or reversing database migrations: Java uses the existing database without schema changes. Successful writes are shared and remain visible to Express. Do not retire Vercel, delete either backend or change routing until operational parity and rollback are verified.
