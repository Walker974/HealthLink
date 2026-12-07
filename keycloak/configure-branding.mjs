// Run once from the repository root after starting the themed Keycloak container.
// Realm import does not overwrite an existing realm; this updates only its login theme.
process.loadEnvFile('.env')
const adminOrigin = process.env.KEYCLOAK_ADMIN_ORIGIN || 'http://localhost:8180'
const publicOrigin = process.env.HEALTHLINK_PUBLIC_ORIGIN || 'http://localhost:5173'
const publicUrl = new URL(publicOrigin)
if (publicOrigin !== publicUrl.origin || (publicUrl.protocol !== 'https:' && !['localhost', '127.0.0.1', '[::1]'].includes(publicUrl.hostname)))
  throw new Error('HEALTHLINK_PUBLIC_ORIGIN must be an HTTPS origin without a trailing slash (localhost HTTP is allowed for development)')
const response = await fetch(adminOrigin + '/realms/master/protocol/openid-connect/token', {
  method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
  body: new URLSearchParams({ grant_type: 'password', client_id: 'admin-cli',
    username: process.env.KEYCLOAK_ADMIN_USERNAME || 'admin', password: process.env.KEYCLOAK_ADMIN_PASSWORD }),
})
if (!response.ok) throw new Error('Could not authenticate the local Keycloak administrator')
const { access_token: token } = await response.json()
const updated = await fetch(adminOrigin + '/admin/realms/healthlink', { method: 'PUT',
  headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
  body: JSON.stringify({ loginTheme: 'healthlink' }),
})
if (!updated.ok) throw new Error('Could not apply the HealthLink login theme: ' + updated.status)
const headers = { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' }
const clients = await fetch(adminOrigin + '/admin/realms/healthlink/clients?clientId=healthlink-web', { headers })
if (!clients.ok) throw new Error('Could not find the HealthLink web client')
const [client] = await clients.json()
if (!client) throw new Error('HealthLink web client is missing')
const clientUpdate = await fetch(adminOrigin + '/admin/realms/healthlink/clients/' + client.id, { method: 'PUT', headers,
  body: JSON.stringify({ rootUrl: publicOrigin, baseUrl: publicOrigin, redirectUris: [publicOrigin + '/*'], webOrigins: [publicOrigin],
    attributes: { ...client.attributes, 'post.logout.redirect.uris': publicOrigin + '/*' } }),
})
if (!clientUpdate.ok) throw new Error('Could not set the HealthLink web origin')
console.log('HealthLink login theme and public web origin configured. Existing accounts, passwords and roles were preserved.')
