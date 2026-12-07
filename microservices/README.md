# HealthLink microservices with Microhooks

This branch implements three Spring Boot 3.5 / Java 17 services connected by the bundled Microhooks framework and Kafka. The root `compose.yaml` now runs this version entirely in Docker. No host Java, Gradle installation, or separately running terminals are required. Keycloak now runs in this stack, with JWT-protected Hospital and Maintenance APIs.

Firebase phone notifications are integrated but disabled until configured. See [Firebase project setup and phone testing](../docs/firebase-notifications.md). Maintenance queues hospital-scoped staff alerts; the existing PWA worker now handles background messaging as well as offline navigation. `HEALTHLINK_PUBLIC_ORIGIN` supports a canonical HTTPS origin for phones and defaults to `http://localhost:5173`.

```text
React PWA :5173 -> nginx gateway :8080
                   /api/hospitals, /api/equipment, /api/staff -> Hospital :8081 -> hospital_db
                   /api/map                       -> Map :8082      -> map_db
                   /api/maintenance               -> Maintenance :8083 -> maintenance_db

Hospital -> Microhooks -> Kafka -> Map copies + Maintenance event handlers
```

## Start from the repository root (PowerShell)

```powershell
# First switch away from the old stack if it is using ports 8080 and 5173.
# This stops its app containers and preserves its databases, users and volumes.
docker compose -p healthlink -f compose.monolith.yaml stop frontend gateway backend-1 backend-2
docker compose -p healthlink -f compose.monolith.yaml stop keycloak keycloak-postgres

# Reuses existing accounts; creates the external volume only on a fresh checkout.
docker volume create healthlink_healthlink_keycloak_postgres

docker compose config --quiet
docker compose up -d --build --wait --wait-timeout 300
# Existing realms are not overwritten by import. Apply their HealthLink login theme once.
node keycloak/configure-branding.mjs
# Apply route-file changes when upgrading an already running gateway.
docker compose exec -T gateway nginx -s reload
docker compose ps
```

Open [HealthLink](http://localhost:5173), the [API gateway](http://localhost:8080/health), or [Kafka UI](http://localhost:8090). Accept the PWA Update prompt if a previous build is cached. Public search initially has no records; provision hospitals and assigned staff through the staff workspace before registering equipment.

The same stack can be started from `microservices/` with `docker compose --env-file ../.env up -d --build --wait --wait-timeout 300`. Both entry points use the project name `healthlink-microservices`. Use one configuration location consistently if you set environment overrides.

| Service | Local URL |
| --- | --- |
| Frontend (public map/search) | http://localhost:5173 |
| Gateway | http://localhost:8080 |
| Hospital Swagger | http://localhost:8081/swagger-ui.html |
| Map Swagger | http://localhost:8082/swagger-ui.html |
| Maintenance Swagger | http://localhost:8083/swagger-ui.html |
| Kafka UI | http://localhost:8090 |
| Keycloak | http://localhost:8180/admin/ |
| HealthLink sign-in endpoint | http://localhost:5173/auth/realms/healthlink |
| PostgreSQL | localhost:15433, user healthlink |
| Kafka external listener | localhost:9092 |

Defaults are for local development and ports bind to loopback. Optional overrides are listed in `microservices/.env.example`. Use the root `.env` for both entry points (pass `--env-file ../.env` from `microservices/`). Set KEYCLOAK_DB_PASSWORD, KEYCLOAK_ADMIN_USERNAME and KEYCLOAK_ADMIN_PASSWORD in the root .env. Existing identity data retains its original credentials. Changing `MICROSERVICES_DB_PASSWORD` does not rotate the password in an existing PostgreSQL volume. The Kafka host port override also updates its EXTERNAL advertised listener; container clients use `kafka:29092` throughout.

## Real map and same-site sign-in

The public search always renders Leaflet/OpenStreetMap, even when a city has no matching equipment. Approximate city centres only set the viewport; hospital pins use coordinates stored on the actual hospital. Unknown cities fall back to a Morocco-wide viewport. No hospital location is inferred from a city name. Search currently lists hospitals with at least one AVAILABLE machine of the selected imaging type. A real base map does not imply there are registered machines in that city.

As PLATFORM_ADMIN, open the staff workspace, choose **Hospital map location**, and enter the verified hospital building's latitude/longitude. The Hospital service validates coordinate ranges and paired values; Microhooks publishes them to Map. Pins appear when the hospital also meets the search criteria. Tile failures display a retry message. OpenStreetMap tiles are fetched normally over HTTPS with attribution; the service worker does not prefetch or persist map tiles for offline use.

The browser uses `VITE_KEYCLOAK_URL=/auth`. Frontend nginx proxies `/auth/` to Keycloak and removes that prefix upstream. Keycloak's public hostname is `http://localhost:5173/auth`, so its forms, assets, token endpoint and logout remain on the HealthLink origin. The separate admin console stays on port 8180; its routes are blocked on the public `/auth` proxy. The `healthlink` login theme inherits Keycloak's standard forms, validation and required-action flows, and supplies HealthLink styling and messages. React never reads the password; authorization code plus S256 PKCE still exchanges the code for an in-memory token. Public password grants remain disabled.

The issuer is now `http://localhost:5173/auth/realms/healthlink`; Hospital and Maintenance validate it while fetching keys directly over the internal Docker network. Sign out and sign in after upgrading because previously issued tokens have the old issuer. The service worker excludes `/auth/` navigation so login pages cannot be replaced with a cached PWA shell. Self-registration remains disabled: hospital staff accounts are provisioned by administrators.

For Vite host development, set `VITE_API_MODE=microservices` and `VITE_KEYCLOAK_URL=/auth` in `frontend/.env`; its `/auth` proxy targets port 8180. Stop the Docker frontend first to free port 5173. Changing the frontend port also requires updating the Keycloak client's redirect URIs and web origins. This local HTTP setup needs matching HTTPS origins before deployment.

Configuration follows Keycloak's [reverse-proxy](https://www.keycloak.org/server/reverseproxy), [hostname](https://www.keycloak.org/server/hostname), and [theme](https://www.keycloak.org/ui-customization/themes) documentation, and the [OpenStreetMap tile policy](https://operations.osmfoundation.org/policies/tiles/).

## Verify the event flow

From the repository root, with PowerShell:

```powershell
.\microservices\scripts\Test-Microservices.ps1
```

The wrapper runs `Test-MicroservicesAuth.mjs` (Node 22+) with the root `.env`. It creates temporary Keycloak users and a temporary password-grant client strictly for testing; passwords and JWTs stay in memory. It removes those users and client in a `finally` block. The normal `healthlink-web` and `healthlink-cli` clients retain their existing PKCE/device-flow settings.

The checks cover actual JWT signatures, missing tokens, missing audience/subject, mismatched staff roles, cross-hospital access, protected equipment creation, Microhooks staff-assignment replication, maintenance technician permissions, restoration events and propagated staff deactivation. Synthetic test hospitals, closed tickets and inactive staff profiles remain explicitly labelled. The test equipment is retired through its authorized manager's API token.

Add `-CheckRestartRecovery` to stop Map, change equipment status while it is offline, restart it and verify catch-up. This temporarily interrupts Map. Override `-BaseUrl` if you changed the gateway port.

The old `scripts/seed.sh` is an unsecured-demo reference; it cannot provision the protected stack's hospital assignments. Use the authenticated staff workspace or the authenticated integration check instead.

## What Docker now packages

- `microservices/Dockerfile` first compiles the four bundled framework parts in dependency order: core, builder, containers/spring, brokers/kafka. A BuildKit cache retains Gradle downloads.
- A separate build invocation per service runs in that service's own working directory. Byte Buddy instruments the entities and writes `.microhooks/source` / `.microhooks/sink` lookup tables there.
- Each non-root Java runtime image contains its boot jar, its own generated `.microhooks` directory, and an external `src/main/resources/application.properties` file.
- `docker/entrypoint.sh` writes the container service name and Kafka address into that external file. This is necessary because Microhooks reads that literal path and does not resolve Spring environment placeholders. The bundled framework Java code is unchanged.
- Database URLs point at the Compose PostgreSQL hostname. The gateway routes to `hospital`, `map` and `maintenance`, instead of `host.docker.internal`.
- PostgreSQL's first-start script creates `hospital_db`, `map_db` and `maintenance_db`. They are separate databases but currently share one development login; database privilege isolation is not implemented.
- Kafka topic initialization must complete before sinks start. `consumers-ready` checks active assignments and initialized offsets for both consumer groups before Hospital starts, preventing first-start event loss from Kafka's default latest-offset behavior. Startup dependencies do not continuously supervise Kafka after boot.
- HTTP healthchecks exercise each application's OpenAPI endpoint; they indicate HTTP readiness, not full continuous end-to-end event health. Run the smoke script for the latter.
- A one-shot storage initializer gives Kafka UID 1000 ownership of its named log volume; the broker itself runs as its normal non-root user.
- PostgreSQL data and Kafka logs/consumer offsets use named volumes. `docker compose down` preserves them; avoid `down -v` when data must be retained. Removing a read database independently while keeping its Kafka group offsets requires an explicit replay/rebuild plan.

## Streams and code map

| Stream | Source | Consumer |
| --- | --- | --- |
| `hospital-service-Hospitals` | Hospital `@Source` / HospitalPublicView | Map HospitalCopy `@Sink` |
| `hospital-service-Equipment` | Equipment `@Source` / EquipmentPublicView | Map EquipmentCopy `@Sink` |
| `hospital-service-Alerts` | Equipment tracked rules + manual EventProducer | Maintenance EquipmentAlertHandler `@CustomSink` |
| `hospital-service-StaffAssignments` | StaffMember `@Source` / StaffAssignmentView | Maintenance StaffAssignmentCopy `@Sink` |

- `hospital/entities`: source entities declare their own `@Id`, required by the current Builder. Status timestamps are numeric milliseconds because its plain Jackson mapper cannot serialize Java time types in source objects.
- `hospital/projections`: public fields shared with Map. Internal hospital notes and purchase cost are omitted. Maintenance's separate alert payload does include serial number; the public map projection does not.
- `hospital/config/MicrohooksConfig`: lazy injectable producer for explicit retirement events.
- `map/config/ReliableSinkRepository`: existing `@Primary` adapter fixes the bundled Spring sink's incorrect update return value without editing framework Java.
- `maintenance/config/MicrohooksEarlyContextLoader`: existing early context initialization lets Byte Buddy's instrumented custom-sink constructor register before Spring application readiness.
- `map/services/MapService`: read model and Haversine distances, queried independently of Hospital.
- `maintenance/services`: event-driven ticket creation, automatic resolution/cancellation and the start-ticket API.
- `frontend/src/features/availability/api.ts`: public UI reads `/api/map/...`.

## Scope differences from the monolith

Keycloak authentication now protects the Hospital and Maintenance services. Both validate the signature, issuer, audience, lifetime and nonblank subject independently, including direct service-port requests. Public Map GET APIs remain anonymous.

Hospital owns staff profiles linked by immutable Keycloak user ID. PLATFORM_ADMIN can create hospitals and link/deactivate staff before it has its own local profile. Managers and technicians require an active matching profile and hospital. Equipment reads/writes are hospital-scoped; only managers create/retire machines or restore AVAILABLE. Technicians can mark UNDER_MAINTENANCE and start their own hospital's work orders. Platform administrators do not inherit equipment permissions.

A `StaffAssignments` Microhooks projection carries only subject, role, hospital ID and active status to Maintenance. It contains no names, emails or credentials. Maintenance authorizes from its local copy; new access fails closed until the assignment arrives. Revocation in Maintenance is eventually consistent with the Hospital source and therefore depends on Kafka delivery; it is not an immediate centralized revocation guarantee.

Operator profiles can authenticate, but operator equipment actions stay denied until department-scoped authorization is ported. Ministry profiles can authenticate; ministry reporting, the append-only audit module, optimistic repair verification and Redis/SSE remain unported. The frontend selects the matching microservices staff workspace using the build-time VITE_API_MODE=microservices setting; it does not pretend that monolith staff endpoints exist.

### Existing accounts and onboarding

The external Keycloak database volume `healthlink_healthlink_keycloak_postgres` is reused so current users, roles and passwords survive. It is excluded from this stack's volume deletion. Stop the old identity containers before first switching ownership to this stack:

```powershell
docker compose -p healthlink -f compose.monolith.yaml stop keycloak keycloak-postgres
docker compose up -d --build --wait --wait-timeout 300
```

Never run two PostgreSQL containers against that same identity volume. Do not remove the volume or use `down -v` if accounts must be kept.

Sign in as the existing HealthLink PLATFORM_ADMIN account, create/select a hospital in the staff workspace, and link each Keycloak user ID with the matching role. A Keycloak master console administrator is not automatically a HealthLink PLATFORM_ADMIN. Existing monolith staff records are not guessed from numeric hospital IDs.

An optional explicit migration is available after starting the old PostgreSQL container: `node microservices/scripts/Test-MicroservicesAuth.mjs --migrate-existing-staff`. Start that database with `docker compose -p healthlink -f compose.monolith.yaml up -d --wait postgres`. The script first runs the integration checks, then copies active, role-matching non-operator profiles. It matches/creates hospitals by their unique hospital codes, preserving the user's actual organization, and skips already linked subjects. Department-scoped operators are deferred. It does not copy passwords, assign Keycloak roles, migrate equipment/audit records, or reactivate existing profiles. The old PostgreSQL container can be stopped again after migration.

Hospital directly accepts status changes; setting AVAILABLE resolves tickets. This differs from the monolith's independent-manager verification workflow. The Map service currently loads copies into memory to aggregate/search; it does not use PostGIS or server-side pagination.

The existing Microhooks integration publishes Kafka messages from JPA callbacks and explicit service calls; it has no transactional outbox. A DB commit and Kafka send are not one atomic transaction. The consumer uses automatic offsets and catches handler failures, so poison messages/retries and crash recovery are not guaranteed by this setup. Kafka retention is finite; retained offsets and logs are not an unlimited source snapshot or automatic full-resynchronization mechanism. Production hardening is separate work.

## Restart, logs and return to the monolith

```powershell
docker compose logs -f hospital map maintenance
docker compose restart map
docker compose down

# Restore the old application stack with its original project and volumes:
docker compose -p healthlink -f compose.monolith.yaml up -d --build
```

The two versions share default host ports, so stop one application's gateway/frontend before starting the other. Their database volumes remain separate; this update does not migrate monolith business records into the new service databases. If you previously ran the old infrastructure-only nested Compose project named `microservices`, stop it before starting this named project; its old volumes are not automatically attached here.

For host runs, Hospital and Maintenance also require KEYCLOAK_ISSUER_URI and KEYCLOAK_JWK_SET_URI matching the local identity server. The original host build is still available with `bash microservices/build.sh` and Java 17, but the default gateway now expects container DNS names. The recommended runnable setup is Compose.
