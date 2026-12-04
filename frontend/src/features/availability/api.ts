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

/**
 * One item of GET /api/map/hospitals. Served by the Public map microservice (MapDtos.HospitalResult),
 * which answers from its own copies of the Hospital service's data (materialized views, CQRS read side).
 */
interface MapHospital {
  hospitalId: number; name: string; city: string; address: string;
  latitude: number | null; longitude: number | null; distanceKm: number | null;
  availableMachines: Record<string, number>; lastStatusChange: string | null;
}

/** Turns a map-service result into the listing the pages already display. */
function toListing(item: MapHospital, type: ImagingCode): HospitalListing {
  return {
    id: item.hospitalId, name: item.name, city: item.city, address: item.address, status: 'AVAILABLE',
    equipmentCount: item.availableMachines[type] ?? 0,
    updatedAt: item.lastStatusChange ?? new Date(0).toISOString(),
    position: item.latitude != null && item.longitude != null ? [item.latitude, item.longitude] : undefined,
    distanceKm: item.distanceKm ?? undefined,
  }
}

/**
 * Hospitals with a working machine of this type near the user, nearest first.
 * The position is rounded to 2 decimals (about 1 km) before it leaves the browser:
 * the backend does not need more (data minimization). These results are not saved offline,
 * so the user's area is never written to the browser's storage.
 */
export async function searchNearby(origin: Position, type: ImagingCode): Promise<AvailabilityResult> {
  const params = new URLSearchParams({ imagingType: type, lat: origin[0].toFixed(2), lng: origin[1].toFixed(2) })
  const data = await api<MapHospital[]>(`/map/hospitals?${params}`)
  const hospitals = data.slice(0, 20).map(item => toListing(item, type))
  return { hospitals, fetchedAt: new Date().toISOString(), source: 'api' }
}

/** One hospital as the map microservice knows it (GET /api/map/hospitals/{id}). */
export interface PublicHospital { id: number; name: string; city: string; address: string }

export async function getPublicHospital(id: number): Promise<PublicHospital> {
  const item = await api<MapHospital>(`/map/hospitals/${id}`)
  return { id: item.hospitalId, name: item.name, city: item.city, address: item.address }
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
    const data = await api<MapHospital[]>(`/map/hospitals?${new URLSearchParams({ imagingType: type, city })}`)
    const hospitals = data.map(item => toListing(item, type)).sort((a, b) => a.name.localeCompare(b.name))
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
