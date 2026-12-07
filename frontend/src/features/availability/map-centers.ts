import type { Position } from './use-geolocation'

// Approximate city centres only control the viewport. They are never hospital pin locations.
const cities: Record<string, Position> = {
  rabat: [34.02, -6.84], casablanca: [33.59, -7.62], fes: [34.03, -5.00],
  marrakech: [31.63, -8.00], tanger: [35.76, -5.83], agadir: [30.43, -9.60],
  meknes: [33.89, -5.55], oujda: [34.68, -1.91], ifrane: [33.53, -5.11],
}

export function cityViewport(city: string): { center: Position; zoom: number } {
  const name = city.normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase()
  return cities[name] ? { center: cities[name], zoom: 12 } : { center: [31.8, -7.1], zoom: 6 }
}
