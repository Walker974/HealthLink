# Phone notifications with Firebase Cloud Messaging

The microservices PWA now includes FCM integration, but live delivery is disabled until a Firebase project is configured. Keycloak remains the identity provider. Firebase is used only for messaging, not sign-in, Firestore or Analytics.

## 1. Create the Firebase project

1. Open the [Firebase console](https://console.firebase.google.com/) and create a project, for example `HealthLink`. Google Analytics is optional and not needed for notifications.
2. In **Project settings → General**, register a **Web app** (`</>`), for example `HealthLink PWA`. Keep your existing Docker hosting; Firebase Hosting is not required.
3. Copy the web configuration's `apiKey`, `projectId`, `messagingSenderId` and `appId`. These identify the browser app and are public values.
4. In **Project settings → Cloud Messaging → Web configuration / Web Push certificates**, generate a key pair and copy its **public** VAPID key.
5. Verify the **Firebase Cloud Messaging API (HTTP v1)** is enabled for the project.
6. In **Project settings → Service accounts → Firebase Admin SDK**, generate a private service-account key for local development. Create the directory with `New-Item -ItemType Directory -Force .local/firebase` and save the downloaded JSON as `.local/firebase/service-account.json` in this repository. This directory is ignored by Git. The JSON is a server credential: do not paste it into a `VITE_` variable or put it in `frontend/public`.

The backend container reads that directory through a read-only mount. The credential is not copied into the frontend or Docker image. For managed cloud deployment, use a workload identity/managed credential rather than distributing long-lived key files.

## 2. Set the public web configuration

Add these to the **root `.env`**, using values from the same Firebase project:

```dotenv
FIREBASE_NOTIFICATIONS_ENABLED=true
VITE_FIREBASE_API_KEY=your-web-api-key
VITE_FIREBASE_PROJECT_ID=your-project-id
VITE_FIREBASE_MESSAGING_SENDER_ID=your-messaging-sender-id
VITE_FIREBASE_APP_ID=your-web-app-id
VITE_FIREBASE_VAPID_KEY=your-public-web-push-key
```

Firebase web values are compiled into the frontend, so rebuild it when they change. For host Vite development, put the same public values in `frontend/.env`. A standalone Maintenance process uses `FIREBASE_PROJECT_ID` and `FIREBASE_CREDENTIALS_PATH` as well as `FIREBASE_NOTIFICATIONS_ENABLED`.

## 3. Use an HTTPS address on the phone

A phone cannot use your PC's `localhost`, and a plain LAN URL such as `http://192.168.x.x:5173` is not a secure context for web push. Deploy behind an HTTPS reverse proxy, or use a trusted HTTPS tunnel forwarding to the PC's frontend at `http://127.0.0.1:5173`.

Once that address is working, add its **origin without a trailing slash** to the root `.env`:

```dotenv
HEALTHLINK_PUBLIC_ORIGIN=https://your-healthlink-host.example
```

Replace the example with your actual address. This configures Keycloak's public hostname, the JWT issuer, allowed CORS origins and the frontend authentication proxy's external scheme. Backend key discovery still uses internal Docker networking. The admin console remains at the PC's local `http://localhost:8180/admin/`.

The repository's `start-dev` identity server and loopback HTTP are development settings. A public production deployment needs production Keycloak configuration, HTTPS at the trusted edge, restricted admin/database access and managed credentials.

## 4. Build and apply the origin

From the repository root, with Docker running:

```powershell
docker compose up -d --build --wait --wait-timeout 300
node keycloak/configure-branding.mjs
```

The second command updates the existing `healthlink-web` client's redirect URIs, web origins and logout redirect to `HEALTHLINK_PUBLIC_ORIGIN`, while preserving accounts and roles. A canonical origin change invalidates tokens with the old issuer, so sign out and sign in again. If the HTTPS tunnel URL changes, update the environment and run both commands again.

Local desktop development can keep `HEALTHLINK_PUBLIC_ORIGIN=http://localhost:5173`, which browsers treat as a development secure context. Use your HTTPS origin for actual phone testing.

## 5. Enable and test on the phone

1. Open the HTTPS HealthLink address on the phone.
2. On **iPhone/iPad**, use Safari, choose **Share → Add to Home Screen**, then open HealthLink using that icon. Web push requires iOS/iPadOS **16.4 or later** and an installed Home Screen web app.
3. On Android, use a browser with Push API support; installing the PWA is recommended.
4. Accept HealthLink's **Update** prompt, if present. The new custom worker handles both the PWA cache and FCM.
5. Sign in as an active **hospital manager** or **maintenance technician** with a matching hospital assignment.
6. In the staff workspace's **Phone notifications** section, tap **Enable notifications**, then allow the browser/OS prompt. Permission is requested only after that tap.
7. Tap **Send me a test**, then put HealthLink in the background. Foreground messages show an in-app toast; background messages show a phone notification. Test requests are limited to one per minute per device.
8. Tap the notification. It opens the staff workspace, where Keycloak/API permissions are checked again.

The test must use the app's button: it exercises the real device registration, current-user authorization, queue, Firebase sender and recipient-aware worker. Firebase Console notification-composer messages use a different payload path and do not test this workflow.

For an event test, register equipment, enable notifications for staff in that hospital, and report it out of service. The Hospital event reaches Maintenance through Kafka/Microhooks; creating its work order queues the alert. Starting, resolving and cancelling a work order also queue updates. No public citizen subscriptions or ministry/operator notifications are implemented in this increment.

## How delivery works

```text
Equipment change → Microhooks/Kafka → Maintenance work-order transaction
                                      ├─ work order saved
                                      └─ per-device push delivery saved
                                               ↓ after commit
                                 scheduled dispatcher → Firebase FCM
                                               ↓
                                 phone browser / service worker
                                               ↓
                                  generic notification → workspace
```

Maintenance owns device registrations and the notification delivery table in `maintenance_db`. A JWT-authenticated registration accepts only an installation UUID and FCM token; the subject comes from Keycloak and the hospital/role come from the local staff projection. Clients cannot choose another hospital or recipient. Existing device ownership cannot be overwritten by another account.

The delivery table is a transactional outbox for these notification side effects: a work-order rollback also rolls back its queued alerts. Workers claim jobs with a database lock and a 90-second lease. Each delivery rechecks the device owner and active manager/technician assignment in the same hospital. Transient Firebase failures receive up to five attempts, with backoff; unregistered tokens are deleted. Notifications older than an hour are discarded, FCM delivery TTL is five minutes, completed delivery history is purged after seven days, and device registrations expire after 30 days without a refresh.

This is best-effort, at-least-once notification delivery. A crash after FCM accepts a message but before the database records success can cause a retry. A stable notification tag reduces duplicate visible alerts; it is not an exactly-once guarantee. The existing Hospital-to-Kafka pipeline still has its previously documented commit/delivery limitations. Phone OS settings, Focus mode, connectivity, permissions and force-quitting can delay or prevent notifications.

The service worker receives data-only messages, checks their recipient against the device's current notification owner, and uses `showNotification`. Clicks always go to the same-origin workspace. Lock-screen payloads include no hospital names, equipment identifiers, serial numbers, repair notes or access tokens.

Signing out clears the local notification owner and visible notifications, unlinks the backend registration where possible, and asks Firebase to delete the device token. Background notifications do not need a live page or a continually refreshed five-minute API access token. Opening their workspace does require a valid staff session. You must explicitly opt in again after signing out.

Staff deactivation/reassignment reaches Maintenance through its Microhooks staff projection, so revocation is eventually consistent. Changing only a Keycloak role is not an immediate push revocation mechanism; deactivate the local staff assignment as well. Already delivered OS notifications cannot be recalled remotely.

## Storage and code map

| Location | Contents / responsibility |
| --- | --- |
| `frontend/src/sw.ts` | PWA precache, navigation exclusions, background messages and safe notification clicks |
| `frontend/src/features/notifications/` | Firebase public config, opt-in, token registration, foreground toast and phone settings |
| Browser `healthlink-push` IndexedDB | Current owner subject and installation preference; no Keycloak token or work-order data |
| Firebase SDK browser stores | Firebase installation and FCM registration metadata/token managed by the SDK |
| `maintenance/notifications/` | Firebase Admin setup, device ownership, transactional queue, delivery and retries |
| `push_devices` | Device UUID, owner subject, FCM token/hash and last-seen/test timestamps |
| `push_deliveries` | Per-device event, hospital/subject boundary, delivery state, attempts and lease |
| `.local/firebase/service-account.json` | Server-only Firebase service-account credential |

FCM tokens are private device endpoints: neither API responses nor logs expose them. This implementation does not subscribe users to public FCM topics. It sends directly to authorized registered devices. Keycloak remains the source of authentication.

## Validation and troubleshooting

```powershell
cd frontend
npm run test:notifications
npm run build
cd ..
docker compose build maintenance
node microservices/scripts/Test-MicroservicesAuth.mjs
```

The Maintenance Docker build runs notification unit tests. They cover revoked recipients, hospital/owner changes, invalid tokens, bounded retries and device ownership. The frontend tests cover explicit opt-in, permission denial, logout cleanup and recipient checks. Tests use fake senders; no live push is sent to existing users.

- **Notifications unavailable:** verify all five public values, the server flag, the JSON file and matching Firebase project ID; rebuild the frontend.
- **Enable button unavailable on iPhone:** install and open the Home Screen app on supported iOS, over HTTPS.
- **Old worker / update error:** accept the PWA update and reload; the older generated worker has no push ownership handler.
- **Permission blocked:** change the site's notification permission in browser/phone settings, then return to HealthLink. The app cannot override an OS denial.
- **Test queued but nothing displayed:** check Focus/notification settings, foreground toast versus background alert, and `docker compose logs maintenance`. Delivery warnings contain an event ID, not a token. Inspect `push_deliveries.state` and `attempts` locally if needed.
- **Sign-in fails after changing the public URL:** rerun `node keycloak/configure-branding.mjs` and sign in through the canonical origin; do not mix an old localhost token with a new HTTPS issuer.

Until a Firebase project and credentials are supplied, local builds, authorization tests and queue logic can be verified, but live FCM delivery to a real phone cannot be verified.

References: [Firebase web setup](https://firebase.google.com/docs/cloud-messaging/web/get-started), [background messages](https://firebase.google.com/docs/cloud-messaging/web/receive-messages), [Admin SDK](https://firebase.google.com/docs/admin/setup), [Safari/Home Screen support](https://firebase.blog/posts/2023/08/fcm-for-safari).
