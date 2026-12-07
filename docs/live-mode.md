# Using real HealthLink data locally

Live mode means that screens use the real Spring API and PostgreSQL records. It does not mean that this development stack is deployed publicly.

## 1. Environment configuration

Your existing root `.env` supplies Compose's database and Keycloak credentials. Keep those existing values, especially when reusing persistent database volumes. The public settings for this PC are:

```dotenv
CORS_ALLOWED_ORIGINS=http://localhost:5173
VITE_ENABLE_DESIGN_PREVIEW=false
```

The frontend's `frontend/.env` is:

```dotenv
VITE_API_BASE_URL=/api
VITE_KEYCLOAK_URL=http://localhost:8180
VITE_KEYCLOAK_REALM=healthlink
VITE_KEYCLOAK_CLIENT_ID=healthlink-web
VITE_ENABLE_DESIGN_PREVIEW=false
API_PROXY_TARGET=http://127.0.0.1:8080
```

These files have different consumers. Compose reads the root `.env`; Vite reads `frontend/.env`. Compose passes the preview flag as a frontend build argument. Set it to `false` in both files so sample workspaces remain disabled in either workflow. The other Docker frontend build arguments already supply the matching API and Keycloak settings.

`VITE_*` values are public browser configuration. Database/admin passwords belong in the root environment. The `healthlink-web` client is public and needs no client secret.

## 2. Start the application

From the repository root:

```powershell
docker compose up -d --build
docker compose ps
```

The current stack consists of PostgreSQL/PostGIS, Keycloak and its database, Redis, two Spring backend instances, the API gateway, and the frontend. The gateway is exposed on port 8080; the backend instances use internal container ports.

Open **http://localhost:5173/** on this PC. Open staff sign-in at **http://localhost:5173/staff**. Use these addresses without `?preview=1`. The disabled preview flag also prevents old preview links from selecting sample data.

After changing frontend environment values, rebuild the frontend image:

```powershell
docker compose build frontend
docker compose up -d frontend
```

Vite embeds public values in the production bundle; a container restart alone does not rebuild them. If an older PWA worker is controlling the page, use its **Update** prompt and reload.

For frontend development with live API data, keep the gateway and dependencies running and replace only the frontend container with Vite:

```powershell
docker compose stop frontend
npm --prefix frontend run dev
```

The same `frontend/.env` applies. Restart Vite after editing it.

## 3. Sign in and create organizational assignments

Keycloak administration is at **http://localhost:8180/admin**. Its bootstrap administrator belongs to the `master` realm. HealthLink application users belong to the **healthlink** realm.

The existing `healthlink-web` client is configured for:

- Redirects: `http://localhost:5173/*`
- Web origin: `http://localhost:5173`
- Authorization Code with PKCE `S256`
- Access-token audience: `healthlink-api`

For the first working hospital workflow:

1. In the **healthlink** realm, ensure an application account has the `PLATFORM_ADMIN` realm role. Sign in to the frontend as that account. An initial platform administrator can open organization provisioning before it has a local staff profile.
2. Create a hospital-manager account in Keycloak, set its credentials, and assign the `HOSPITAL_MANAGER` realm role. Copy its Keycloak user ID.
3. In the frontend administrator workspace, choose **Link staff accounts**. Link that user ID to the existing hospital with the same `HOSPITAL_MANAGER` role. Keycloak role and local profile role must match.
4. Sign in as the manager. Under **Departments**, create a department and note its ID.
5. Create and link an operator and a technician in the same way. The operator needs `RADIOLOGY_OPERATOR`, the hospital, and that department. The technician needs `MAINTENANCE_TECHNICIAN` and the hospital.

The frontend does not create Keycloak accounts or assign realm roles. It creates the local staff assignment for an account that already exists in Keycloak. A Keycloak console administrator is not automatically an application platform administrator.

## 4. Initialize imaging reference data

Equipment registration requires an existing, active imaging type. Flyway migration `V4__standard_imaging_catalog.sql` initializes `MRI`, `CT`, `XRAY`, and `US` when the backend starts. Existing names and inactive entries are preserved. No sample hospitals, machines, or users are created.

Check the catalog with `GET /api/imaging-types`. A platform administrator can add further types using `POST /api/imaging-types` with a body such as `{"code":"PET_CT","name":"PET-CT"}`. The equipment registration form loads its options from this API and disables registration when no types are available.

Creation/modification actor fields remain empty for the migration's initial reference entries. Normal application writes resolve their actor from the signed-in staff profile.

## 5. Register and use equipment

1. Sign in as the manager and register a machine with a unique serial number, the department ID, and an existing imaging code such as `MRI`.
2. Note its equipment ID. Live equipment, repairs, and history screens currently open records by ID; the full hospital-wide inventory API is still pending.
3. In public search, choose the hospital's actual city and the registered imaging type. Available equipment should appear in the results.
4. The operator can report a fault. The technician accepts it and submits repair findings. An independent manager verifies the repair before it becomes publicly available again.

Ministry reporting is not connected to a live summary API in the current frontend. A live map also needs verified coordinates and a connected map-search UI. Empty results reflect actual records; failed requests do not switch to samples.

## Using an iPhone

These `localhost` URLs are for the PC. Live staff sign-in on a phone needs a trusted HTTPS setup and a Keycloak hostname the phone can reach, with matching frontend redirects and JWT issuer settings. The HTTP LAN link used for visual previews is insufficient for the Keycloak adapter's PKCE browser APIs and production PWA offline behavior.

## Quick diagnostics

- `401`: no valid access token, an expired token, or incorrect issuer/audience.
- `403`: the application role or local staff assignment does not allow the operation.
- Empty public results: check the actual hospital city, existing imaging code, and available equipment records.
- Missing imaging type during registration: complete the reference-data step above.
- Old sample banner after rebuilding: activate the offered PWA update and reload.

For the full role and transaction rules, see [security](security.md) and [maintenance](maintenance.md).
