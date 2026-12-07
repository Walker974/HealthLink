import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Brand } from '@/components/shared/brand'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { ErrorState, LoadingState } from '@/components/shared/page-state'
import { useAuth } from '@/features/auth/auth-provider'
import { staffRoles, roleLabels, type StaffProfile, type StaffRole } from '@/features/auth/types'
import { api } from '@/lib/api/client'
import { useOnline } from '@/lib/use-online'
import { NotificationSettings } from '@/features/notifications/notification-settings'

interface Hospital { id: number; name: string; code: string; city: string; address: string; latitude?: number | null; longitude?: number | null; internalNotes?: string | null }
interface Machine { id: number; model: string; serialNumber: string; imagingType: string; status: string }
interface Ticket { id: number; model: string; status: string; note: string }

export function MicroservicesWorkspace({ role, profile }: { role: StaffRole; profile?: StaffProfile }) {
  const auth = useAuth()
  const online = useOnline()
  const client = useQueryClient()
  const admin = role === 'PLATFORM_ADMIN'
  const hospitalStaff = ['HOSPITAL_MANAGER', 'MAINTENANCE_TECHNICIAN'].includes(role)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [staffRole, setStaffRole] = useState<StaffRole>('HOSPITAL_MANAGER')
  const [locationHospitalId, setLocationHospitalId] = useState('')
  const hospitals = useQuery({ queryKey: ['microservices', 'hospitals'], enabled: admin || hospitalStaff,
    queryFn: () => api<Hospital[]>('/hospitals', { authenticated: true }) })
  const staff = useQuery({ queryKey: ['microservices', 'staff'], enabled: admin,
    queryFn: () => api<StaffProfile[]>('/staff', { authenticated: true }) })
  const equipment = useQuery({ queryKey: ['microservices', 'equipment'], enabled: hospitalStaff,
    queryFn: () => api<Machine[]>('/equipment', { authenticated: true }) })
  const tickets = useQuery({ queryKey: ['microservices', 'tickets'], enabled: hospitalStaff,
    queryFn: () => api<Ticket[]>('/maintenance/work-orders', { authenticated: true }), retry: false })

  async function perform(action: () => Promise<unknown>, success: string) {
    setBusy(true); setError(''); setMessage('')
    try { await action(); await client.invalidateQueries({ queryKey: ['microservices'] }); setMessage(success) }
    catch (failure) { setError(failure instanceof Error ? failure.message : 'The operation could not be completed.') }
    finally { setBusy(false) }
  }
  function values(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    return Object.fromEntries(new FormData(event.currentTarget)) as Record<string, string>
  }
  async function createHospital(event: FormEvent<HTMLFormElement>) {
    const form = event.currentTarget; const body = values(event)
    await perform(async () => { await api('/hospitals', { authenticated: true, method: 'POST', body: JSON.stringify(body) }); form.reset() }, 'Hospital created.')
  }
  async function saveLocation(event: FormEvent<HTMLFormElement>, hospital: Hospital) {
    const body = values(event)
    await perform(() => api(`/hospitals/${hospital.id}`, { authenticated: true, method: 'PUT', body: JSON.stringify({
      code: hospital.code, name: hospital.name, city: hospital.city, address: hospital.address,
      internalNotes: hospital.internalNotes, latitude: Number(body.latitude), longitude: Number(body.longitude),
    }) }), 'Hospital coordinates saved. The public map will synchronize shortly.')
  }
  async function linkStaff(event: FormEvent<HTMLFormElement>) {
    const form = event.currentTarget; const body = values(event)
    const needsHospital = ['HOSPITAL_MANAGER', 'RADIOLOGY_OPERATOR', 'MAINTENANCE_TECHNICIAN'].includes(staffRole)
    await perform(async () => {
      await api('/staff', { authenticated: true, method: 'POST', body: JSON.stringify({ ...body, role: staffRole,
        hospitalId: needsHospital ? Number(body.hospitalId) : null, departmentId: null }) })
      form.reset()
    }, 'Staff profile linked. Sign in again as that user. Maintenance access follows once the assignment is synchronized.')
  }
  async function register(event: FormEvent<HTMLFormElement>) {
    const form = event.currentTarget; const body = values(event)
    await perform(async () => {
      await api('/equipment', { authenticated: true, method: 'POST', body: JSON.stringify({ ...body, hospitalId: profile?.hospitalId }) })
      form.reset()
    }, 'Equipment registered.')
  }
  const disabled = busy || !online
  return <div className="site-width py-8">
    <header className="mb-8 flex flex-wrap items-center justify-between gap-4"><Brand /><div className="flex gap-3">
      <Button variant="outline" asChild><Link to="/">Public search</Link></Button>
      <Button variant="outline" onClick={() => void client.invalidateQueries({ queryKey: ['microservices'] })}>Refresh</Button>
      <Button onClick={() => void auth.logout()}>Sign out</Button>
    </div></header>
    <div className="page-heading"><div><span className="section-kicker">{roleLabels[role]}</span><h1>{profile?.fullName || auth.name}</h1>
      <p>{admin ? 'Manage hospitals and staff access.' : hospitals.data?.[0]?.name || 'Your staff workspace'}</p></div></div>
    {!online && <p className="form-alert" role="status">Reconnect before submitting changes.</p>}
    {error && <p className="form-alert" role="alert">{error}</p>}
    {message && <p className="care-notice mb-6" role="status">{message}</p>}
    {hospitalStaff && profile && <NotificationSettings subject={profile.keycloakSubject!} />}
    {hospitals.error && <ErrorState error={hospitals.error} />}
    {admin && <>
      <div className="admin-grid">
        <section className="surface admin-panel"><h2>Add a hospital</h2><form onSubmit={event => void createHospital(event)}>
          {(['code', 'name', 'city', 'address'] as const).map(field => <div className="form-field" key={field}><label htmlFor={`hospital-${field}`}>{field[0].toUpperCase() + field.slice(1)}</label><Input id={`hospital-${field}`} name={field} required maxLength={field === 'code' ? 30 : 160} /></div>)}
          <Button disabled={disabled}>Create hospital</Button>
        </form></section>
        <section className="surface admin-panel"><h2>Link a staff account</h2><p>Create the user and matching realm role in Keycloak, then link its immutable user ID here.</p>
          <form onSubmit={event => void linkStaff(event)}>
            <div className="form-field"><label htmlFor="staff-subject">Keycloak user ID</label><Input id="staff-subject" name="keycloakSubject" required maxLength={255} /></div>
            <div className="form-field"><label htmlFor="staff-name">Full name</label><Input id="staff-name" name="fullName" required maxLength={120} /></div>
            <div className="form-field"><label htmlFor="staff-email">Email</label><Input id="staff-email" name="email" type="email" required maxLength={254} /></div>
            <div className="form-field"><label htmlFor="staff-role">Role</label><select id="staff-role" className="plain-select" value={staffRole} onChange={event => setStaffRole(event.target.value as StaffRole)}>{staffRoles.map(item => <option key={item} value={item}>{roleLabels[item]}</option>)}</select></div>
            {['HOSPITAL_MANAGER', 'RADIOLOGY_OPERATOR', 'MAINTENANCE_TECHNICIAN'].includes(staffRole) && <div className="form-field"><label htmlFor="staff-hospital">Hospital</label><select id="staff-hospital" className="plain-select" name="hospitalId" required><option value="">Choose hospital</option>{hospitals.data?.map(item => <option key={item.id} value={item.id}>{item.name} — {item.city}</option>)}</select></div>}
            <Button disabled={disabled}>Link staff profile</Button>
          </form></section>
      </div>
      <section className="surface admin-panel mt-6"><h2>Hospital map location</h2>
        <p>Use the verified coordinates of the hospital building. City centres are only used to centre the map.</p>
        <div className="form-field"><label htmlFor="location-hospital">Hospital</label><select id="location-hospital" className="plain-select" value={locationHospitalId} onChange={event => setLocationHospitalId(event.target.value)}><option value="">Choose hospital</option>{hospitals.data?.map(item => <option key={item.id} value={item.id}>{item.name} · {item.city}</option>)}</select></div>
        {hospitals.data?.filter(item => String(item.id) === locationHospitalId).map(hospital => <form key={`${hospital.id}:${hospital.latitude}:${hospital.longitude}`} className="form-grid" onSubmit={event => void saveLocation(event, hospital)}>
          <div className="form-field"><label htmlFor="hospital-latitude">Latitude</label><Input id="hospital-latitude" name="latitude" type="number" min={-90} max={90} step="any" required defaultValue={hospital.latitude ?? ''} placeholder="e.g. 34.020" /></div>
          <div className="form-field"><label htmlFor="hospital-longitude">Longitude</label><Input id="hospital-longitude" name="longitude" type="number" min={-180} max={180} step="any" required defaultValue={hospital.longitude ?? ''} placeholder="e.g. -6.840" /></div>
          <Button disabled={disabled}>Save map location</Button>
        </form>)}
      </section>
      <section className="surface admin-panel mt-6"><h2>Staff access</h2>{staff.error && <ErrorState error={staff.error} />}
        {staff.data?.map(person => <div className="mini-equipment-item" key={person.id}><div><strong>{person.fullName}</strong><p>{roleLabels[person.role]} · {person.active ? 'Active' : 'Inactive'} · Hospital {person.hospitalId || '—'}</p></div>
          {person.active && person.keycloakSubject !== profile?.keycloakSubject && <Button variant="outline" disabled={disabled} onClick={() => void perform(() => api(`/staff/${person.id}/deactivate`, { authenticated: true, method: 'POST' }), 'Staff access deactivated. Maintenance applies the change when the event arrives.')}>Deactivate</Button>}</div>)}
      </section>
    </>}
    {hospitalStaff && <>
      {role === 'HOSPITAL_MANAGER' && <section className="surface admin-panel mb-6"><h2>Register equipment</h2><form className="form-grid" onSubmit={event => void register(event)}>
        <div className="form-field"><label htmlFor="machine-serial">Serial number</label><Input id="machine-serial" name="serialNumber" required maxLength={60} /></div>
        <div className="form-field"><label htmlFor="machine-model">Model</label><Input id="machine-model" name="model" required maxLength={120} /></div>
        <div className="form-field"><label htmlFor="machine-type">Imaging type</label><select id="machine-type" className="plain-select" name="imagingType">{['MRI', 'CT', 'XRAY', 'US'].map(type => <option key={type}>{type}</option>)}</select></div>
        <Button disabled={disabled}>Register equipment</Button>
      </form></section>}
      <section className="surface admin-panel mb-6"><h2>Hospital equipment</h2>
        {equipment.isPending ? <LoadingState /> : equipment.error ? <ErrorState error={equipment.error} /> : !equipment.data?.length ? <p>No equipment registered in your hospital yet.</p> : equipment.data.map(machine => <div className="mini-equipment-item" key={machine.id}>
          <div><strong>{machine.model}</strong><p>{machine.serialNumber} · {machine.imagingType} · {machine.status.replaceAll('_', ' ')}</p></div>
          <div className="flex flex-wrap gap-2">{(role === 'HOSPITAL_MANAGER' ? ['OUT_OF_SERVICE', 'UNDER_MAINTENANCE', 'AVAILABLE'] : role === 'RADIOLOGY_OPERATOR' ? ['OUT_OF_SERVICE'] : ['UNDER_MAINTENANCE']).filter(status => status !== machine.status).map(status => <Button key={status} variant="outline" disabled={disabled} onClick={() => void perform(() => api(`/equipment/${machine.id}/status`, { authenticated: true, method: 'PATCH', body: JSON.stringify({ status }) }), 'Status updated. The public map and maintenance tickets will synchronize shortly.')}>{status === 'OUT_OF_SERVICE' ? 'Report fault' : status === 'AVAILABLE' ? 'Mark available' : 'Begin maintenance'}</Button>)}</div>
        </div>)}
      </section>
      <section className="surface admin-panel"><h2>Maintenance tickets</h2>
        {tickets.error ? <><ErrorState error={tickets.error} /><p>New staff assignments may take a moment to synchronize. Use Refresh to retry.</p></> : tickets.isPending ? <LoadingState /> : !tickets.data?.length ? <p>No maintenance tickets in your hospital.</p> : tickets.data.map(ticket => <div className="mini-equipment-item" key={ticket.id}><div><strong>{ticket.model} · {ticket.status}</strong><p>{ticket.note}</p></div>
          {role === 'MAINTENANCE_TECHNICIAN' && ticket.status === 'OPEN' && <Button disabled={disabled} onClick={() => void perform(() => api(`/maintenance/work-orders/${ticket.id}/start`, { authenticated: true, method: 'PATCH' }), 'Work order started.')}>Start work order</Button>}
        </div>)}
      </section>
    </>}
    {role === 'MINISTRY_OFFICER' && <section className="surface admin-panel"><h2>Ministry account</h2><p>Your sign-in and staff profile are active. Ministry reporting has not yet been ported to this service architecture.</p><Button asChild><Link to="/">View public availability</Link></Button></section>}
    {role === 'RADIOLOGY_OPERATOR' && <section className="surface admin-panel"><h2>Operator account</h2><p>Your sign-in and staff profile are active. Department-scoped access must be ported before operator equipment actions can be enabled.</p></section>}
  </div>
}
