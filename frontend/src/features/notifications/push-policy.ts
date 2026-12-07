export interface PushData { recipient?: string; eventId?: string; url?: string }

export function acceptsPush(owner: string | undefined, data: PushData | undefined): boolean {
  return !!owner && data?.recipient === owner && typeof data.eventId === 'string' && /^[0-9a-f-]{36}$/i.test(data.eventId)
}

// Notification payloads cannot turn a click into an open redirect or an authenticated API request.
export function notificationDestination(origin: string): string { return new URL('/workspace', origin).href }
