/// <reference lib="webworker" />
import { clientsClaim } from 'workbox-core'
import { cleanupOutdatedCaches, createHandlerBoundToURL, precacheAndRoute } from 'workbox-precaching'
import { NavigationRoute, registerRoute } from 'workbox-routing'
import { createStore, del, get, set } from 'idb-keyval'
import { firebaseConfig, firebaseConfigured } from './features/notifications/firebase-config'
import { acceptsPush, notificationDestination, type PushData } from './features/notifications/push-policy'
import { initializeApp } from '@firebase/app'
import { getMessaging, onBackgroundMessage } from '@firebase/messaging/sw'

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: Array<{ url: string; revision?: string | null }> }
const state = createStore('healthlink-push', 'state')
clientsClaim()
precacheAndRoute(self.__WB_MANIFEST)
cleanupOutdatedCaches()
registerRoute(new NavigationRoute(createHandlerBoundToURL('/index.html'), {
  denylist: [/^\/api(?:\/|$)/, /^\/auth(?:\/|$)/, /^\/realms\//, /^\/swagger/],
}))

self.addEventListener('message', event => {
  if (event.data?.type === 'SKIP_WAITING') { void self.skipWaiting(); return }
  if (event.data?.type !== 'HEALTHLINK_PUSH_OWNER') return
  event.waitUntil((async () => {
    try {
      const previous = await get<string>('owner', state)
      const next = typeof event.data.subject === 'string' ? event.data.subject : undefined
      if (next) await set('owner', next, state)
      else await del('owner', state)
      if (!next || next !== previous) for (const notification of await self.registration.getNotifications()) notification.close()
      event.ports[0]?.postMessage({ ok: true })
    } catch { event.ports[0]?.postMessage({ ok: false }) }
  })())
})

// Register our click handler before initializing Firebase, as required by its messaging SDK.
self.addEventListener('notificationclick', event => {
  event.stopImmediatePropagation()
  event.notification.close()
  event.waitUntil((async () => {
    const owner = await get<string>('owner', state).catch(() => undefined)
    if (!acceptsPush(owner, event.notification.data as PushData)) return
    const url = notificationDestination(self.location.origin)
    const tabs = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
    const existing = tabs.find(tab => new URL(tab.url).origin === self.location.origin && new URL(tab.url).pathname.startsWith('/workspace')) as WindowClient | undefined
    if (existing) { await existing.navigate(url); await existing.focus() }
    else await self.clients.openWindow(url)
  })())
})

if (firebaseConfigured) try {
  // Initialize synchronously so the push listener exists when a suspended worker wakes up.
  const messaging = getMessaging(initializeApp(firebaseConfig, 'healthlink-push'))
  onBackgroundMessage(messaging, async payload => {
    const owner = await get<string>('owner', state).catch(() => undefined)
    if (!acceptsPush(owner, payload.data)) return
    await self.registration.showNotification('Staff workspace update', {
      body: 'Open HealthLink to review the latest update.', icon: '/icon-192.png', badge: '/icon-192.png',
      tag: 'healthlink-' + payload.data!.eventId,
      data: { recipient: owner, eventId: payload.data!.eventId },
    })
  })
} catch { /* Unsupported browsers keep offline/PWA features; never log a push payload. */ }
