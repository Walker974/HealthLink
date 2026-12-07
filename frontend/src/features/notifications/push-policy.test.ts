import { describe, expect, it } from 'vitest'
import { acceptsPush, notificationDestination } from './push-policy'

describe('notification recipient boundaries', () => {
  const data = { recipient: 'user-a', eventId: 'f77b8237-2649-4aaa-ae42-6050c0dd4b59' }
  it('accepts only the signed-in notification owner', () => {
    expect(acceptsPush('user-a', data)).toBe(true)
    expect(acceptsPush('user-b', data)).toBe(false)
    expect(acceptsPush(undefined, data)).toBe(false)
    expect(acceptsPush('user-a', { ...data, eventId: undefined })).toBe(false)
  })
  it('always navigates to a local workspace rather than trusting push URLs', () => {
    expect(notificationDestination('https://healthlink.example')).toBe('https://healthlink.example/workspace')
  })
})
