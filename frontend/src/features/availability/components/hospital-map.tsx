import { useEffect, useState } from 'react'
import { CircleMarker, MapContainer, TileLayer, Marker, Tooltip, useMap } from 'react-leaflet'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import type { HospitalListing } from '../types'
import type { Position } from '../use-geolocation'
import { cityViewport } from '../map-centers'

function MapViewport({ hospitals, selectedId, userPosition, city }: {
  hospitals: HospitalListing[]; selectedId?: number; userPosition?: Position; city: string;
}) {
  const map = useMap()
  // Zoom so that every hospital pin, and the user's position if known, is visible.
  useEffect(() => {
    const positions = [...hospitals.flatMap(h => h.position ? [h.position] : []), ...(userPosition ? [userPosition] : [])]
    if (positions.length > 1) map.fitBounds(L.latLngBounds(positions), { padding: [65, 65], maxZoom: 12 })
    else if (positions.length === 1) map.setView(positions[0], 12)
    else { const viewport = cityViewport(city); map.setView(viewport.center, viewport.zoom) }
  }, [hospitals, userPosition, city, map])
  useEffect(() => {
    const observer = new ResizeObserver(() => map.invalidateSize())
    observer.observe(map.getContainer())
    return () => observer.disconnect()
  }, [map])
  useEffect(() => {
    const selected = hospitals.find(h => h.id === selectedId)
    if (selected?.position) map.panTo(selected.position, { animate: true })
  }, [selectedId, hospitals, map])
  return null
}

export default function HospitalMap({ hospitals, selectedId, onSelect, userPosition, city }: {
  hospitals: HospitalListing[]; selectedId?: number; onSelect: (hospital: HospitalListing) => void;
  /** The user's position: drawn as a blue dot when the user chose "Near me". */
  userPosition?: Position;
  city: string;
}) {
  const [tileError, setTileError] = useState(false)
  const [tileAttempt, setTileAttempt] = useState(0)
  const viewport = cityViewport(city)
  return <><MapContainer center={viewport.center} zoom={viewport.zoom} scrollWheelZoom={false} className="hospital-map" attributionControl>
    <TileLayer key={tileAttempt} attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
      url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
      eventHandlers={{ tileerror: () => setTileError(true), tileload: () => setTileError(false) }} />
    <MapViewport hospitals={hospitals} selectedId={selectedId} userPosition={userPosition} city={city} />
    {userPosition && <CircleMarker center={userPosition} radius={9}
      pathOptions={{ color: '#ffffff', weight: 3, fillColor: '#2563eb', fillOpacity: 1 }}>
      <Tooltip direction="top" offset={[0, -8]}>Your location</Tooltip>
    </CircleMarker>}
    {hospitals.filter(h => h.position).map((hospital, index) => <Marker key={hospital.id} position={hospital.position!}
      title={hospital.name} eventHandlers={{ click: () => onSelect(hospital) }}
      icon={L.divIcon({ className: `hospital-marker ${hospital.status.toLowerCase()} ${hospital.id === selectedId ? 'is-selected' : ''}`,
        html: `<span><b>${index + 1}</b></span>`, iconSize: [35, 42], iconAnchor: [17, 42] })}>
      <Tooltip direction="top" offset={[0, -35]}>{hospital.name}</Tooltip>
    </Marker>)}
  </MapContainer>
    {tileError && <div className="map-notice" role="status">Map tiles could not load. Check your connection.
      <button type="button" onClick={() => { setTileError(false); setTileAttempt(value => value + 1) }}>Retry map</button>
    </div>}
    {!tileError && !hospitals.some(hospital => hospital.position) && <div className="map-notice" role="status">
      {hospitals.length ? 'Hospitals are listed, but their coordinates have not been added yet.' : 'No matching hospitals to pin. You can still explore the map.'}
    </div>}
  </>
}
