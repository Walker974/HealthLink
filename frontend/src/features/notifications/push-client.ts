import { createStore, del, get, set } from 'idb-keyval'
import { api } from '@/lib/api/client'
import { firebaseConfig, firebaseConfigured, vapidKey } from './firebase-config'
import { acceptsPush } from './push-policy'
import { getKeycloak } from '@/features/auth/keycloak'

const state = createStore('healthlink-push', 'state')
interface Preference { subject: string; installationId: string }
let generation = 0
let activeSubject: string | undefined
let unsubscribe: (() => void) | undefined
let pendingBind: Promise<void> | undefined

export async function notificationSupport(): Promise<string | undefined> {
  if (!window.isSecureContext) return 'Notifications require HTTPS on your phone.'
  const ios = /iPad|iPhone|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
  if (ios && !window.matchMedia('(display-mode: standalone)').matches && !(navigator as Navigator & { standalone?: boolean }).standalone)
    return 'On iPhone, install HealthLink on your Home Screen and open it there first (iOS 16.4 or later).'
  if (!('Notification' in window) || !('serviceWorker' in navigator) || !('PushManager' in window)) return 'This browser does not support background notifications.'
  if (!firebaseConfigured) return 'Phone notifications are not available yet. Contact your administrator.'
  const { isSupported } = await import('@firebase/messaging')
  return await isSupported() ? undefined : 'Push messaging is not supported by this browser.'
}

async function messaging() {
  const [{ initializeApp, getApps }, sdk] = await Promise.all([import('@firebase/app'), import('@firebase/messaging')])
  const app = getApps().find(item => item.name === 'healthlink-push') || initializeApp(firebaseConfig, 'healthlink-push')
  return { sdk, instance: sdk.getMessaging(app) }
}

async function worker(): Promise<ServiceWorkerRegistration> {
  const registration = await navigator.serviceWorker.getRegistration('/')
  if (!registration?.active) throw new Error('Install the latest HealthLink update and reload before enabling notifications.')
  // The old generated offline worker has no ownership handler. The handshake below fails closed.
  return registration
}
async function setOwner(subject?: string) {
  if (!('serviceWorker' in navigator)) return
  const registration = await worker()
  await new Promise<void>((resolve, reject) => {
    const channel = new MessageChannel()
    const timer = setTimeout(() => { channel.port1.close(); reject(new Error('Update HealthLink before enabling notifications.')) }, 5000)
    channel.port1.onmessage = event => {
      clearTimeout(timer); channel.port1.close()
      if (event.data?.ok) resolve(); else reject(new Error('Device storage is unavailable for notifications.'))
    }
    registration.active!.postMessage({ type: 'HEALTHLINK_PUSH_OWNER', subject }, [channel.port2])
  })
}

export async function savedPushPreference(subject: string): Promise<boolean> {
  return (await get<Preference>('preference', state).catch(() => undefined))?.subject === subject
}

async function bind(subject: string) {
  const attempt = ++generation
  const { enabled } = await api<{ enabled: boolean }>('/maintenance/notifications/status', { authenticated: true })
  if (!enabled) throw new Error('Phone notifications are not available yet. Contact your administrator.')
  if (getKeycloak().tokenParsed?.sub !== subject) throw new Error('Your account changed. Reload before enabling notifications.')
  const { sdk, instance } = await messaging()
  const registration = await worker()
  let current = await get<Preference>('preference', state)
  if (current && current.subject !== subject) {
    await setOwner()
    await del('preference', state)
    await sdk.deleteToken(instance).catch(() => false)
    current = undefined
  }
  if (generation !== attempt) return
  const preference = current?.subject === subject ? current : { subject, installationId: crypto.randomUUID() }
  const token = await sdk.getToken(instance, { vapidKey, serviceWorkerRegistration: registration })
  if (!token) throw new Error('This browser could not register for notifications.')
  await api('/maintenance/notifications/devices', { authenticated: true, method: 'PUT', body: JSON.stringify({ token, installationId: preference.installationId }) })
  if (generation !== attempt) {
    await api(`/maintenance/notifications/devices/${preference.installationId}`, { authenticated: true, method: 'DELETE' }).catch(() => {})
    await sdk.deleteToken(instance).catch(() => false)
    return
  }
  try {
    if (getKeycloak().tokenParsed?.sub !== subject) throw new Error('Your account changed. Reload before enabling notifications.')
    await setOwner(subject)
    await set('preference', preference, state)
  } catch (error) {
    await api(`/maintenance/notifications/devices/${preference.installationId}`, { authenticated: true, method: 'DELETE' }).catch(() => {})
    await sdk.deleteToken(instance).catch(() => false)
    throw error
  }
  if (generation !== attempt) return // Logout waits for this task and clears ownership again.
  activeSubject = subject
  unsubscribe?.()
  unsubscribe = sdk.onMessage(instance, payload => {
    if (!acceptsPush(activeSubject, payload.data)) return
    void import('sonner').then(({ toast }) => toast.info('Staff workspace update', {
      description: 'Open HealthLink to review the latest update.',
      action: { label: 'Open', onClick: () => window.location.assign('/workspace') },
    }))
  })
}

export async function enablePush(subject: string) {
  // Call directly in the button's gesture: iOS rejects permission prompts deferred behind awaits.
  if (!('Notification' in window)) throw new Error('This browser does not support notifications.')
  const permission = await Notification.requestPermission()
  if (permission !== 'granted') throw new Error('Notifications are blocked. You can change this in browser or phone settings.')
  const problem = await notificationSupport()
  if (problem) throw new Error(problem)
  const task = bind(subject); pendingBind = task
  try { await task } finally { if (pendingBind === task) pendingBind = undefined }
}

export async function resumePush(subject: string) {
  if (pendingBind) return pendingBind
  const preference = await get<Preference>('preference', state).catch(() => undefined)
  if (preference && preference.subject !== subject) { await disconnectPushDevice(); return }
  if (!preference) return
  if (!('Notification' in window) || Notification.permission !== 'granted') { await disconnectPushDevice(); return }
  const problem = await notificationSupport()
  if (problem) return
  const task = bind(subject); pendingBind = task
  try { await task } finally { if (pendingBind === task) pendingBind = undefined }
}

export async function disconnectPushDevice() {
  ++generation; activeSubject = undefined; unsubscribe?.(); unsubscribe = undefined
  // Clear ownership first, before any network call, so queued messages cannot cross account boundaries.
  await del('owner', state).catch(() => {})
  await setOwner().catch(() => {})
  // An in-flight registration must settle before logout can finish clearing its ownership.
  await pendingBind?.catch(() => {})
  await del('owner', state).catch(() => {})
  await setOwner().catch(() => {})
  const preference = await get<Preference>('preference', state).catch(() => undefined)
  await del('preference', state).catch(() => {})
  if (preference) {
    await api(`/maintenance/notifications/devices/${preference.installationId}`, { authenticated: true, method: 'DELETE' }).catch(() => {})
    if (firebaseConfigured) {
      const { sdk, instance } = await messaging()
      await sdk.deleteToken(instance).catch(() => false)
    }
  }
}

export async function testPush(subject: string) {
  const preference = await get<Preference>('preference', state)
  if (!preference || preference.subject !== subject) throw new Error('Enable notifications on this device first.')
  await api(`/maintenance/notifications/devices/${preference.installationId}/test`, { authenticated: true, method: 'POST' })
}
