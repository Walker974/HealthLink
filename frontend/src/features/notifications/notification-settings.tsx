import { useEffect, useState } from 'react'
import { Bell, BellOff } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { api } from '@/lib/api/client'
import { disconnectPushDevice, enablePush, notificationSupport, resumePush, savedPushPreference, testPush } from './push-client'

export function NotificationSettings({ subject }: { subject: string }) {
  const [enabled, setEnabled] = useState(false)
  const [reason, setReason] = useState<string | undefined>('Checking notification support…')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  useEffect(() => {
    let live = true
    async function refresh() {
      try {
        let problem = await notificationSupport()
        if (!problem) {
          const status = await api<{ enabled: boolean }>('/maintenance/notifications/status', { authenticated: true })
          if (!status.enabled) problem = 'Phone notifications are not available yet. Contact your administrator.'
        }
        if (live) setReason(problem)
        if (!problem) await resumePush(subject)
        if (live) setEnabled(await savedPushPreference(subject))
      } catch (error) { if (live) setMessage(error instanceof Error ? error.message : 'Notifications could not reconnect.') }
    }
    void refresh()
    const focus = () => { void refresh() }
    window.addEventListener('focus', focus)
    return () => { live = false; window.removeEventListener('focus', focus) }
  }, [subject])
  async function toggle() {
    setBusy(true); setMessage('')
    try {
      if (enabled) { await disconnectPushDevice(); setEnabled(false) }
      else { await enablePush(subject); setEnabled(true) }
    } catch (error) { setMessage(error instanceof Error ? error.message : 'Could not update notifications.') }
    finally { setBusy(false) }
  }
  async function test() {
    setBusy(true)
    try { await testPush(subject); setMessage('Test queued. Put HealthLink in the background to check your phone notification.') }
    catch (error) { setMessage(error instanceof Error ? error.message : 'The test could not be queued.') }
    finally { setBusy(false) }
  }
  return <section className="surface admin-panel mb-6" aria-label="Phone notifications">
    <div className="flex items-center gap-2"><Bell size={20} /><h2>Phone notifications</h2></div>
    <p>Receive maintenance updates for your hospital, even when HealthLink is in the background. Enable them separately on each device.</p>
    {reason && <p role="status" className="muted-copy">{reason}</p>}
    <div className="mt-4 flex flex-wrap gap-3"><Button variant={enabled ? 'outline' : 'default'} disabled={busy || (!enabled && !!reason)} onClick={() => void toggle()}>
      {enabled ? <BellOff size={16} /> : <Bell size={16} />}{enabled ? 'Turn off on this device' : 'Enable notifications'}
    </Button>{enabled && <Button variant="outline" disabled={busy} onClick={() => void test()}>Send me a test</Button>}</div>
    {message && <p className="mt-3" role="status">{message}</p>}
    <p className="muted-copy mt-3">Lock-screen alerts contain no hospital or equipment details. Signing out turns off notifications on this device.</p>
  </section>
}
