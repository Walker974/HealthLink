import { useQuery } from '@tanstack/react-query'
import { get, set } from 'idb-keyval'
import { z } from 'zod'
import { api } from '@/lib/api/client'
import type { Equipment } from '@/features/equipment/types'
import type { AvailabilityResult, HospitalListing, ImagingCode } from './types'
import type { Position } from './use-geolocation'
import { previewAvailability } from './preview-data'

const listingSchema = z.object({
  id: z.number(), name: z.string(), city: z.string(), address: z.string(),
  status: z.enum(['AVAILABLE', 'OUT_OF_SERVICE', 'UNDER_MAINTENANCE']),
  equipmentCount: z.number(), updatedAt: z.string(),
  // Saved with the search so the offline copy keeps its map positions.
  position: z.tuple([z.number(), z.number()]).optional(),
})

/** One item of GET /api/availability/nearby (backend: AvailabilityDtos.NearbyHospitalResponse). */
interface NearbyHospital {
  hospitalId: number; hospitalName: string; city: string; address: string;
  latitude: number; longitude: number; distanceKm: number; availableCount: number; lastStatusChange: string;
}

/**
 * Hospitals with a working machine of this type near the user, nearest first.
 * The position is rounded to 2 decimals (about 1 km) before it leaves the browser:
 * the backend does not need more (data minimization). These results are not saved offline,
 * so the user's area is never written to the browser's storage.
 */
export async function searchNearby(origin: Position, type: ImagingCode): Promise<AvailabilityResult> {
  const params = new URLSearchParams({
    type, lat: origin[0].toFixed(2), lng: origin[1].toFixed(2),
    radiusKm: '500', // the backend's maximum, so far-away users still see the nearest hospitals
    limit: '20',
  })
  const data = await api<NearbyHospital[]>(`/availability/nearby?${params}`)
  const hospitals: HospitalListing[] = data.map(item => ({
    id: item.hospitalId, name: item.hospitalName, city: item.city, address: item.address,
    status: 'AVAILABLE', equipmentCount: item.availableCount, updatedAt: item.lastStatusChange,
    position: [item.latitude, item.longitude], distanceKm: item.distanceKm,
  }))
  return { hospitals, fetchedAt: new Date().toISOString(), source: 'api' }
}

/** The part of GET /api/organization/hospitals/{id} we need. null = location not recorded yet. */
interface HospitalLocation { latitude: number | null; longitude: number | null }

/**
 * Adds each hospital's map position, read from the public endpoint GET /api/organization/hospitals/{id}.
 * A hospital whose position can't be read stays in the list, just without a pin.
 */
async function addPositions(hospitals: HospitalListing[]): Promise<HospitalListing[]> {
  return Promise.all(hospitals.map(async hospital => {
    const details = await api<HospitalLocation>(`/organization/hospitals/${hospital.id}`).catch(() => undefined)
    return details && details.latitude != null && details.longitude != null
      ? { ...hospital, position: [details.latitude, details.longitude] as Position }
      : hospital
  }))
}
const snapshotSchema = z.object({ hospitals: z.array(listingSchema), fetchedAt: z.string().datetime() })

export function groupAvailableEquipment(equipment: Equipment[]): HospitalListing[] {
  const hospitals = new Map<number, HospitalListing>()
  for (const machine of equipment) {
    if (machine.status !== 'AVAILABLE') continue
    if (!Number.isSafeInteger(machine.hospitalId) || !machine.hospitalName || !machine.city) {
      throw new Error('Hospital details are temporarily unavailable. Please try again shortly.')
    }
    const existing = hospitals.get(machine.hospitalId)
    if (existing) {
      existing.equipmentCount++
      if (machine.statusUpdatedAt > existing.updatedAt) existing.updatedAt = machine.statusUpdatedAt
    } else hospitals.set(machine.hospitalId, { id: machine.hospitalId, name: machine.hospitalName,
      city: machine.city, address: machine.address, status: 'AVAILABLE', equipmentCount: 1, updatedAt: machine.statusUpdatedAt,
    })
  }
  return [...hospitals.values()].sort((a, b) => a.name.localeCompare(b.name))
}

export async function searchAvailability(city: string, type: ImagingCode, preview: boolean): Promise<AvailabilityResult> {
  if (preview) return { hospitals: previewAvailability(city, type), fetchedAt: new Date().toISOString(), source: 'preview' }
  const key = `healthlink:public-search:v1:${JSON.stringify([city, type])}`
  try {
    if (!navigator.onLine) throw new Error('offline')
    const data = await api<Equipment[]>(`/equipment/available?${new URLSearchParams({ type, city })}`)
    const hospitals = await addPositions(groupAvailableEquipment(data))
    const result: AvailabilityResult = { hospitals, fetchedAt: new Date().toISOString(), source: 'api' }
    // A blocked/full browser store must never turn a successful API read into an error.
    await set(key, { hospitals: result.hospitals, fetchedAt: result.fetchedAt }).catch(() => undefined)
    return result
  } catch (error) {
    const cached = snapshotSchema.safeParse(await get(key).catch(() => undefined))
    if (cached.success) return { ...cached.data, source: 'offline' }
    throw error
  }
}

/** With a user position: search near it. Without one: search by city, as before. */
export function useAvailability(city: string, type: ImagingCode, preview: boolean, origin?: Position) {
  return useQuery({ queryKey: ['availability', preview ? 'preview' : 'live', origin ? origin.join(',') : city, type],
    queryFn: () => origin ? searchNearby(origin, type) : searchAvailability(city, type, preview),
    networkMode: 'always', staleTime: 5_000, retry: false,
  })
}
