import { useEffect } from 'react'
import { CircleMarker, MapContainer, TileLayer, Marker, Tooltip, useMap } from 'react-leaflet'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import type { HospitalListing } from '../types'
import type { Position } from '../use-geolocation'

function MapViewport({ hospitals, selectedId, userPosition }: {
  hospitals: HospitalListing[]; selectedId?: number; userPosition?: Position;
}) {
  const map = useMap()
  // Zoom so that every hospital pin, and the user's position if known, is visible.
  useEffect(() => {
    const positions = [...hospitals.flatMap(h => h.position ? [h.position] : []), ...(userPosition ? [userPosition] : [])]
    if (positions.length > 1) map.fitBounds(L.latLngBounds(positions), { padding: [65, 65], maxZoom: 12 })
    else if (positions.length === 1) map.setView(positions[0], 12)
  }, [hospitals, userPosition, map])
  useEffect(() => {
    const selected = hospitals.find(h => h.id === selectedId)
    if (selected?.position) map.panTo(selected.position, { animate: true })
  }, [selectedId, hospitals, map])
  return null
}

export default function HospitalMap({ hospitals, selectedId, onSelect, userPosition }: {
  hospitals: HospitalListing[]; selectedId?: number; onSelect: (hospital: HospitalListing) => void;
  /** The user's position: drawn as a blue dot when the user chose "Near me". */
  userPosition?: Position;
}) {
  return <MapContainer center={[34.010, -6.840]} zoom={12} scrollWheelZoom={false} className="hospital-map" attributionControl>
    <TileLayer attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
      url="https://tile.openstreetmap.org/{z}/{x}/{y}.png" />
    <MapViewport hospitals={hospitals} selectedId={selectedId} userPosition={userPosition} />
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
}
