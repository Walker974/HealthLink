import { useCallback, useState } from 'react'

/** A point on the map: [latitude, longitude], the format Leaflet uses. */
export type Position = [number, number]

type GeolocationState = {
  status: 'idle' | 'locating' | 'ready' | 'denied' | 'unavailable'
  position?: Position
}

/**
 * Asks the browser for the user's position, only when locate() is called (a button click),
 * so the user always chooses to share it. The position stays in memory: it is never saved.
 */
export function useGeolocation() {
  const [state, setState] = useState<GeolocationState>({ status: 'idle' })

  const locate = useCallback(() => {
    // Old browsers, or pages not served over HTTPS/localhost, have no Geolocation API.
    if (!('geolocation' in navigator)) { setState({ status: 'unavailable' }); return }
    setState(current => ({ ...current, status: 'locating' }))
    navigator.geolocation.getCurrentPosition(
      // Success: keep latitude and longitude.
      result => setState({ status: 'ready', position: [result.coords.latitude, result.coords.longitude] }),
      // Failure: the user clicked "Block", or the position could not be found.
      error => setState({ status: error.code === error.PERMISSION_DENIED ? 'denied' : 'unavailable' }),
      // City-level accuracy is enough; reuse a position up to 5 minutes old; give up after 10 seconds.
      { enableHighAccuracy: false, maximumAge: 300_000, timeout: 10_000 },
    )
  }, [])

  // Forget the position and go back to searching by city.
  const clear = useCallback(() => setState({ status: 'idle' }), [])

  return { ...state, locate, clear }
}
