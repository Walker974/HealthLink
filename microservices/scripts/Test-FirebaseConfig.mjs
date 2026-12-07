// Validates the configured sender against FCM without delivering a message to any device.
// Run from the repository root. Credentials and access tokens never leave process memory/log privately.
import { readFileSync } from 'node:fs'
import { createSign } from 'node:crypto'

process.loadEnvFile('.env')
const account = JSON.parse(readFileSync('.local/firebase/service-account.json', 'utf8'))
if (account.type !== 'service_account' || account.project_id !== process.env.VITE_FIREBASE_PROJECT_ID)
  throw new Error('The server credential and Firebase web project do not match')
const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url')
const issued = Math.floor(Date.now() / 1000)
const unsigned = encode({ alg: 'RS256', typ: 'JWT' }) + '.' + encode({
  iss: account.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging',
  aud: 'https://oauth2.googleapis.com/token', iat: issued, exp: issued + 300,
})
const assertion = unsigned + '.' + createSign('RSA-SHA256').update(unsigned).sign(account.private_key, 'base64url')
const authorized = await fetch('https://oauth2.googleapis.com/token', {
  method: 'POST', signal: AbortSignal.timeout(15000), headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
  body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }),
})
if (!authorized.ok) throw new Error('Firebase sender authentication failed: HTTP ' + authorized.status)
const { access_token } = await authorized.json()
const validation = await fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(account.project_id)}/messages:send`, {
  method: 'POST', signal: AbortSignal.timeout(15000), headers: { Authorization: 'Bearer ' + access_token, 'Content-Type': 'application/json' },
  body: JSON.stringify({ validate_only: true, message: { topic: 'healthlink-config-verification',
    data: { eventId: 'configuration-verification' }, webpush: { headers: { TTL: '300' } },
  } }),
})
if (!validation.ok) {
  const result = await validation.json().catch(() => ({}))
  throw new Error('FCM configuration check failed: HTTP ' + validation.status + ' ' + (result.error?.status || ''))
}
console.log('PASS: Firebase authenticated the server identity and accepted an FCM validation-only request. No notification was sent.')
