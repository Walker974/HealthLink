import { createHash, randomBytes } from 'node:crypto'
import { spawnSync } from 'node:child_process'

// Run from the repository root. Passwords/tokens stay in memory and are never printed.
process.loadEnvFile('.env')
const apiOrigin = process.env.HEALTHLINK_API_ORIGIN || 'http://127.0.0.1:8080'
const publicOrigin = process.env.HEALTHLINK_PUBLIC_ORIGIN || 'http://localhost:5173'
const keycloak = process.env.HEALTHLINK_AUTH_ORIGIN || publicOrigin + '/auth'
const keycloakAdmin = process.env.KEYCLOAK_ADMIN_ORIGIN || 'http://localhost:8180'
const suffix = randomBytes(6).toString('hex')
const clientId = 'healthlink-auth-check-' + suffix
const users = []
const profiles = []
let client
let adminSession
let platformToken
let machine
let managerToken

async function http(origin, path, { token, method = 'GET', body, expected = 200, form } = {}) {
  const response = await fetch(origin + path, { method, signal: AbortSignal.timeout(15000),
    headers: { ...(token ? { Authorization: 'Bearer ' + token } : {}),
      ...(body || form ? { 'Content-Type': form ? 'application/x-www-form-urlencoded' : 'application/json' } : {}) },
    ...(form ? { body: new URLSearchParams(form) } : body ? { body: JSON.stringify(body) } : {}) })
  if (response.status !== expected) throw new Error(`${method} ${path} expected ${expected}, got ${response.status}`)
  const data = await response.json().catch(() => null)
  return { data, location: response.headers.get('location') }
}
const kc = (path, options = {}) => http(keycloakAdmin, '/admin/realms/healthlink' + path, { token: adminSession, ...options })
const api = async (path, token, method = 'GET', body, expected = 200) =>
  (await http(apiOrigin, '/api' + path, { token, method, body, expected })).data
const pass = message => console.log('PASS: ' + message)
async function wait(check, description) {
  const deadline = Date.now() + 60000
  while (Date.now() < deadline) {
    try { if (await check()) { pass(description); return } } catch { /* transient startup/replication failure */ }
    await new Promise(resolve => setTimeout(resolve, 500))
  }
  throw new Error('Timed out: ' + description)
}
async function createUser(label, role) {
  const username = `auth-check-${label}-${suffix}`
  const password = randomBytes(24).toString('base64url') + 'aA1!'
  const created = await kc('/users', { method: 'POST', expected: 201, body: {
    username, enabled: true, firstName: 'Security', lastName: 'Check', email: username + '@example.test',
    emailVerified: true, requiredActions: [], credentials: [{ type: 'password', value: password, temporary: false }],
  } })
  const id = created.location.split('/').at(-1)
  users.push(id)
  const realmRole = (await kc('/roles/' + role)).data
  await kc(`/users/${id}/role-mappings/realm`, { method: 'POST', body: [realmRole], expected: 204 })
  const session = (await http(keycloak, '/realms/healthlink/protocol/openid-connect/token', {
    method: 'POST', form: { grant_type: 'password', client_id: clientId, username, password },
  })).data
  return { id, username, password, email: username + '@example.test', token: session.access_token, role }
}
async function link(user, hospitalId, role = user.role) {
  const profile = await api('/staff', platformToken, 'POST', {
    keycloakSubject: user.id, fullName: 'Security check ' + suffix, email: user.email, role, hospitalId,
  }, 201)
  profiles.push(profile)
  return profile
}

// Exercise the real PWA client's authorization-code/PKCE flow without changing its settings.
async function webSignIn(user) {
  const verifier = randomBytes(48).toString('base64url')
  const state = randomBytes(24).toString('hex')
  const redirectUri = publicOrigin + '/workspace'
  const cookies = new Map()
  async function request(url, options = {}) {
    const response = await fetch(url, { ...options, redirect: 'manual', signal: AbortSignal.timeout(15000),
      headers: { ...options.headers, Cookie: [...cookies].map(([name, value]) => name + '=' + value).join('; ') } })
    for (const cookie of response.headers.getSetCookie()) {
      const first = cookie.split(';')[0]; const separator = first.indexOf('=')
      cookies.set(first.slice(0, separator), first.slice(separator + 1))
    }
    return response
  }
  const authUrl = new URL(keycloak + '/realms/healthlink/protocol/openid-connect/auth')
  authUrl.search = new URLSearchParams({ client_id: 'healthlink-web', redirect_uri: redirectUri,
    response_type: 'code', scope: 'openid', state, code_challenge_method: 'S256',
    code_challenge: createHash('sha256').update(verifier).digest('base64url') }).toString()
  const login = await request(authUrl)
  const html = await login.text()
  const action = html.match(/<form[^>]*action="([^"]+)"/i)?.[1]?.replaceAll('&amp;', '&')
  if (login.status !== 200 || !action) throw new Error('PWA client could not open the Keycloak login form')
  if (new URL(action).origin !== new URL(redirectUri).origin || !new URL(action).pathname.startsWith('/auth/'))
    throw new Error('Sign-in left the HealthLink website')
  if (!html.includes('healthlink.css') || !html.includes('Sign in to HealthLink')) throw new Error('HealthLink login branding is missing')
  const submitted = await request(action, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ username: user.username, password: user.password, credentialId: '' }) })
  const location = submitted.headers.get('location')
  if (![302, 303].includes(submitted.status) || !location) throw new Error('PWA client sign-in did not return an authorization code')
  const callback = new URL(location)
  if (callback.origin + callback.pathname !== redirectUri || callback.searchParams.get('state') !== state || !callback.searchParams.has('code'))
    throw new Error('PWA client returned an invalid sign-in callback')
  return (await http(keycloak, '/realms/healthlink/protocol/openid-connect/token', { method: 'POST', form: {
    grant_type: 'authorization_code', client_id: 'healthlink-web', redirect_uri: redirectUri,
    code: callback.searchParams.get('code'), code_verifier: verifier,
  } })).data
}

try {
  adminSession = (await http(keycloakAdmin, '/realms/master/protocol/openid-connect/token', { method: 'POST', form: {
    grant_type: 'password', client_id: 'admin-cli', username: process.env.KEYCLOAK_ADMIN_USERNAME || 'admin',
    password: process.env.KEYCLOAK_ADMIN_PASSWORD,
  } })).data.access_token
  const created = await kc('/clients', { method: 'POST', expected: 201, body: {
    clientId, protocol: 'openid-connect', publicClient: true, enabled: true, directAccessGrantsEnabled: true,
    standardFlowEnabled: false, fullScopeAllowed: true, defaultClientScopes: ['healthlink-api'],
  } })
  client = created.location.split('/').at(-1)
  const platform = await createUser('admin', 'PLATFORM_ADMIN')
  platformToken = platform.token
  const manager = await createUser('manager', 'HOSPITAL_MANAGER')
  managerToken = manager.token
  const technician = await createUser('technician', 'MAINTENANCE_TECHNICIAN')
  const foreignTech = await createUser('foreign', 'MAINTENANCE_TECHNICIAN')
  const mismatched = await createUser('mismatched', 'HOSPITAL_MANAGER')
  const operator = await createUser('operator', 'RADIOLOGY_OPERATOR')
  const first = await api('/hospitals', platformToken, 'POST', { code: 'AUTH_A_' + suffix,
    name: 'Authorization check A', city: 'AuthTest', address: 'Synthetic test hospital' }, 201)
  const second = await api('/hospitals', platformToken, 'POST', { code: 'AUTH_B_' + suffix,
    name: 'Authorization check B', city: 'AuthTest', address: 'Synthetic test hospital' }, 201)
  await api('/hospitals/' + first.id, platformToken, 'PUT', { ...first, latitude: 91, longitude: -5 }, 400)
  await api('/hospitals/' + first.id, platformToken, 'PUT', { ...first, latitude: 33.53, longitude: -5.11 })
  await api('/staff/me', manager.token, 'GET', undefined, 403)
  pass('A token role without a staff assignment is denied')
  await link(manager, first.id); await link(technician, first.id); await link(foreignTech, second.id)
  await link(mismatched, first.id, 'MAINTENANCE_TECHNICIAN'); await link(operator, first.id)
  const webSession = await webSignIn(manager)
  manager.token = webSession.access_token
  managerToken = manager.token
  const own = await api('/staff/me', manager.token)
  if (own.keycloakSubject !== manager.id || own.hospitalId !== first.id) throw new Error('Staff identity does not match JWT subject')
  pass('The real healthlink-web PKCE sign-in resolves the linked staff profile')
  await api('/staff/me', mismatched.token, 'GET', undefined, 403)
  await api('/staff/me', undefined, 'GET', undefined, 401)
  const pieces = manager.token.split('.')
  pieces[2] = (pieces[2][0] === 'a' ? 'b' : 'a') + pieces[2].slice(1)
  await api('/staff/me', pieces.join('.'), 'GET', undefined, 401)
  pass('Missing tokens, invalid signatures and mismatched staff roles are rejected')
  await api('/hospitals/' + second.id, manager.token, 'GET', undefined, 403)
  await api('/equipment?hospitalId=' + second.id, manager.token, 'GET', undefined, 403)
  await api('/equipment', operator.token, 'GET', undefined, 403)
  pass('Cross-hospital access and unported department-scoped operator actions fail closed')
  const body = { serialNumber: 'AUTH-' + suffix, model: 'Authorization check scanner', imagingType: 'MRI', hospitalId: first.id }
  const technicianRole = (await kc('/roles/MAINTENANCE_TECHNICIAN')).data
  await kc(`/users/${mismatched.id}/role-mappings/realm`, { method: 'POST', body: [technicianRole], expected: 204 })
  const multiRoleToken = (await http(keycloak, '/realms/healthlink/protocol/openid-connect/token', {
    method: 'POST', form: { grant_type: 'password', client_id: clientId, username: mismatched.username, password: mismatched.password },
  })).data.access_token
  await api('/equipment', multiRoleToken, 'POST', body, 403)
  pass('Extra JWT roles cannot override the local staff assignment')
  await api('/equipment', platformToken, 'POST', body, 403)
  await api('/equipment', foreignTech.token, 'POST', body, 403)
  machine = await api('/equipment', manager.token, 'POST', body, 201)
  pass('Only an assigned manager can register equipment')
  await wait(async () => (await api('/map/hospitals?imagingType=MRI&city=AuthTest', undefined)).some(item => item.hospitalId === first.id),
    'Protected source writes reach the public Map projection')
  await wait(async () => {
    const mapHospital = (await api('/map/hospitals?imagingType=MRI&city=AuthTest', undefined)).find(item => item.hospitalId === first.id)
    return mapHospital?.latitude === 33.53 && mapHospital?.longitude === -5.11
  }, 'Validated hospital coordinates reach the public map')
  await wait(async () => {
    const response = await fetch(apiOrigin + '/api/maintenance/work-orders', { headers: { Authorization: 'Bearer ' + technician.token } })
    return response.status === 200
  }, 'Staff assignment reaches Maintenance via Microhooks')
  const pushStatus = await api('/maintenance/notifications/status', technician.token)
  await api('/maintenance/notifications/status', undefined, 'GET', undefined, 401)
  await api('/maintenance/notifications/status', operator.token, 'GET', undefined, 403)
  if (!pushStatus.enabled) {
    await api('/maintenance/notifications/devices', technician.token, 'PUT', {
      installationId: '00000000-0000-4000-8000-000000000000', token: 'auth-check-not-a-real-fcm-token',
    }, 503)
    pass('Unconfigured push fails closed without accepting device tokens')
  }
  if (process.argv.includes('--check-restart-recovery')) {
    await new Promise(resolve => setTimeout(resolve, 6000))
    const stopped = spawnSync('docker', ['compose', 'stop', 'map'], { stdio: 'inherit', timeout: 45000 })
    if (stopped.status !== 0) throw new Error('Could not stop Map for recovery check')
    try { await api(`/equipment/${machine.id}/status`, manager.token, 'PATCH', { status: 'OUT_OF_SERVICE' }) }
    finally {
      const started = spawnSync('docker', ['compose', 'start', 'map'], { stdio: 'inherit', timeout: 60000 })
      if (started.status !== 0) throw new Error('Could not restart Map')
    }
    await wait(async () => (await api('/map/hospitals/' + first.id, undefined)).machines.some(item => item.model === body.model && item.status === 'OUT_OF_SERVICE'),
      'Map catches up after an authenticated write during its outage')
  } else await api(`/equipment/${machine.id}/status`, manager.token, 'PATCH', { status: 'OUT_OF_SERVICE' })
  let order
  await wait(async () => { order = (await api('/maintenance/work-orders', technician.token)).find(item => item.equipmentId === machine.id && item.status === 'OPEN'); return !!order }, 'Protected fault event opens a maintenance work order')
  await api(`/maintenance/work-orders/${order.id}/start`, foreignTech.token, 'PATCH', undefined, 403)
  await api(`/maintenance/work-orders/${order.id}/start`, manager.token, 'PATCH', undefined, 403)
  await api(`/maintenance/work-orders/${order.id}/start`, technician.token, 'PATCH')
  pass('Maintenance enforces technician role and hospital ownership')
  await api(`/equipment/${machine.id}/status`, technician.token, 'PATCH', { status: 'AVAILABLE' }, 403)
  await api(`/equipment/${machine.id}/status`, manager.token, 'PATCH', { status: 'AVAILABLE' })
  await wait(async () => (await api('/maintenance/work-orders', technician.token)).some(item => item.id === order.id && item.status === 'RESOLVED'), 'Restoration still resolves the ticket through Kafka')
  const technicianProfile = profiles.find(item => item.keycloakSubject === technician.id)
  await api(`/staff/${technicianProfile.id}/deactivate`, platformToken, 'POST')
  await api('/staff/me', technician.token, 'GET', undefined, 403)
  await wait(async () => (await fetch(apiOrigin + '/api/maintenance/work-orders', { headers: { Authorization: 'Bearer ' + technician.token } })).status === 403,
    'Deactivation propagates to Maintenance and blocks the existing JWT')
  await api('/maintenance/notifications/status', technician.token, 'GET', undefined, 403)
  await api('/map/hospitals', undefined)
  pass('Public search remains accessible without authentication')

  const scopes = (await kc('/client-scopes')).data
  const apiScope = scopes.find(item => item.name === 'healthlink-api')
  await kc(`/clients/${client}/default-client-scopes/${apiScope.id}`, { method: 'DELETE', expected: 204 })
  const wrongAudience = (await http(keycloak, '/realms/healthlink/protocol/openid-connect/token', {
    method: 'POST', form: { grant_type: 'password', client_id: clientId, username: manager.username, password: manager.password },
  })).data.access_token
  await api('/staff/me', wrongAudience, 'GET', undefined, 401)
  pass('Tokens without the required HealthLink audience/subject are rejected')

  const logout = await fetch(keycloak + '/realms/healthlink/protocol/openid-connect/logout?' + new URLSearchParams({
    id_token_hint: webSession.id_token, post_logout_redirect_uri: publicOrigin + '/', client_id: 'healthlink-web',
  }), { redirect: 'manual', signal: AbortSignal.timeout(15000) })
  if (logout.status !== 302 || logout.headers.get('location') !== publicOrigin + '/') throw new Error('Sign-out did not return to HealthLink')
  pass('Sign-out returns to the HealthLink website')

  if (process.argv.includes('--migrate-existing-staff')) {
    const statement = `SELECT json_build_object('hospitals', COALESCE((SELECT json_agg(json_build_object(
      'id',id,'code',code,'name',name,'city',city,'address',address)) FROM hospitals WHERE active=TRUE),'[]'::json),
      'staff',COALESCE((SELECT json_agg(json_build_object('keycloakSubject',keycloak_subject,'fullName',full_name,
      'email',email,'role',role,'hospitalId',hospital_id)) FROM staff_members WHERE active=TRUE AND keycloak_subject IS NOT NULL),'[]'::json));`
    const result = spawnSync('docker', ['compose', '-p', 'healthlink', '-f', 'compose.monolith.yaml', 'exec', '-T',
      'postgres', 'sh', '-c', 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At'], { input: statement, encoding: 'utf8', timeout: 15000 })
    if (result.status !== 0) throw new Error('Could not read legacy staff assignments')
    const legacy = JSON.parse(result.stdout.trim())
    const existingStaff = await api('/staff', platformToken)
    const existingHospitals = await api('/hospitals', platformToken)
    let migrated = 0; let deferredOperators = 0
    for (const member of legacy.staff) {
      if (member.role === 'RADIOLOGY_OPERATOR') { deferredOperators++; continue }
      if (existingStaff.some(item => item.keycloakSubject === member.keycloakSubject)) continue
      const account = await kc('/users/' + encodeURIComponent(member.keycloakSubject))
      const assignedRoles = (await kc(`/users/${account.data.id}/role-mappings/realm/composite`)).data
      if (!account.data.enabled || !assignedRoles.some(item => item.name === member.role)) continue
      let hospitalId = null
      if (member.hospitalId != null) {
        const legacyHospital = legacy.hospitals.find(item => item.id === member.hospitalId)
        if (!legacyHospital) continue
        let hospital = existingHospitals.find(item => item.code === legacyHospital.code)
        if (!hospital) {
          hospital = await api('/hospitals', platformToken, 'POST', { ...legacyHospital, id: undefined }, 201)
          existingHospitals.push(hospital)
        }
        hospitalId = hospital.id
      }
      await api('/staff', platformToken, 'POST', { ...member, hospitalId }, 201)
      migrated++
    }
    console.log(JSON.stringify({ migratedExistingStaffProfiles: migrated, deferredDepartmentScopedOperators: deferredOperators }))
  }
  console.log('Authenticated microservices integration checks passed.')
} finally {
  if (platformToken) {
    if (machine && managerToken) await api('/equipment/' + machine.id, managerToken, 'DELETE', { reason: 'Authenticated integration check finished' }, 204).catch(() => {})
    // Leave only explicitly labelled, inactive staff test records and test hospital history.
    for (const profile of profiles) await api(`/staff/${profile.id}/deactivate`, platformToken, 'POST').catch(() => {})
  }
  for (const id of users) await kc('/users/' + id, { method: 'DELETE', expected: 204 }).catch(() => {})
  if (client) await kc('/clients/' + client, { method: 'DELETE', expected: 204 }).catch(() => {})
  console.log('Removed temporary Keycloak test accounts and password-grant client.')
}
