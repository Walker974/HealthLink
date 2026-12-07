import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  state: new Map<string, unknown>(), api: vi.fn(), getToken: vi.fn(), deleteToken: vi.fn(),
  permission: vi.fn(), onMessage: vi.fn(),
}))
vi.mock('idb-keyval', () => ({
  createStore: vi.fn(), get: async (key: string) => mocks.state.get(key),
  set: async (key: string, value: unknown) => { mocks.state.set(key, value) },
  del: async (key: string) => { mocks.state.delete(key) },
}))
vi.mock('@/lib/api/client', () => ({ api: mocks.api }))
vi.mock('@/features/auth/keycloak', () => ({ getKeycloak: () => ({ tokenParsed: { sub: 'user-a' } }) }))
vi.mock('./firebase-config', () => ({ firebaseConfigured: true, firebaseConfig: { projectId: 'test' }, vapidKey: 'public-key' }))
vi.mock('@firebase/app', () => ({ getApps: () => [], initializeApp: () => ({}) }))
vi.mock('@firebase/messaging', () => ({
  getMessaging: () => ({}), isSupported: async () => true, getToken: mocks.getToken,
  deleteToken: mocks.deleteToken, onMessage: mocks.onMessage,
}))

beforeEach(() => {
  vi.resetModules(); vi.clearAllMocks(); mocks.state.clear()
  mocks.permission.mockResolvedValue('granted'); mocks.getToken.mockResolvedValue('private-device-token')
  mocks.deleteToken.mockResolvedValue(true); mocks.onMessage.mockReturnValue(() => {})
  mocks.api.mockResolvedValue({ enabled: true })
  vi.stubGlobal('window', { isSecureContext: true, matchMedia: () => ({ matches: false }), Notification: {}, PushManager: {} })
  const registration = { active: { postMessage: (message: { subject?: string }, ports: MessagePort[]) => {
    if (message.subject) mocks.state.set('owner', message.subject); else mocks.state.delete('owner')
    ports[0].postMessage({ ok: true }); ports[0].close()
  } } }
  vi.stubGlobal('navigator', { userAgent: 'test', platform: 'Linux', maxTouchPoints: 0,
    serviceWorker: { getRegistration: async () => registration },
  })
  vi.stubGlobal('PushManager', class {})
  vi.stubGlobal('Notification', { permission: 'granted', requestPermission: mocks.permission })
})
afterEach(() => vi.unstubAllGlobals())

describe('device notification lifecycle', () => {
  it('never prompts or registers a token without explicit opt-in', async () => {
    const push = await import('./push-client')
    await push.notificationSupport(); await push.resumePush('user-a')
    expect(mocks.permission).not.toHaveBeenCalled(); expect(mocks.getToken).not.toHaveBeenCalled()
    expect(mocks.api).not.toHaveBeenCalled()
  })
  it('registers only device data and clears the local owner before logout cleanup', async () => {
    const push = await import('./push-client')
    await push.enablePush('user-a')
    expect(mocks.permission).toHaveBeenCalledOnce()
    expect(mocks.state.get('owner')).toBe('user-a')
    const registration = mocks.api.mock.calls.find(([path]) => path.endsWith('/devices'))!
    expect(Object.keys(JSON.parse(registration[1].body)).sort()).toEqual(['installationId', 'token'])
    mocks.api.mockImplementation(async (_path, options) => {
      if (options?.method === 'DELETE') expect(mocks.state.get('owner')).toBeUndefined()
      return { enabled: true }
    })
    await push.disconnectPushDevice()
    expect(mocks.state.get('owner')).toBeUndefined(); expect(mocks.state.get('preference')).toBeUndefined()
    expect(mocks.deleteToken).toHaveBeenCalledOnce()
  })
  it('does not enable a device when notification permission is denied', async () => {
    mocks.permission.mockResolvedValue('denied')
    const push = await import('./push-client')
    await expect(push.enablePush('user-a')).rejects.toThrow('blocked')
    expect(mocks.getToken).not.toHaveBeenCalled(); expect(mocks.api).not.toHaveBeenCalled()
  })
  it('cannot restore notification ownership when registration completes during logout', async () => {
    let completeToken!: (token: string) => void
    mocks.getToken.mockImplementation(() => new Promise<string>(resolve => { completeToken = resolve }))
    const push = await import('./push-client')
    const enabling = push.enablePush('user-a')
    await vi.waitFor(() => expect(mocks.getToken).toHaveBeenCalledOnce())
    const loggingOut = push.disconnectPushDevice()
    completeToken('private-device-token')
    await enabling; await loggingOut
    expect(mocks.state.get('owner')).toBeUndefined(); expect(mocks.state.get('preference')).toBeUndefined()
    expect(mocks.deleteToken).toHaveBeenCalled()
  })
})
