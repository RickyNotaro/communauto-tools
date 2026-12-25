import { ref, onMounted } from 'vue';

export interface LatLng {
  lat: number;
  lng: number;
}

// Default: Montreal downtown
const DEFAULT_LOCATION: LatLng = { lat: 45.5017, lng: -73.5673 };

// Shared by every view, so switching tabs does not ask the GPS again
const userLocation = ref<LatLng>(DEFAULT_LOCATION);
const locationError = ref<string | null>(null);
const locating = ref(false);
let located = false;

function errorMessage(error: GeolocationPositionError): string {
  if (error.code === error.PERMISSION_DENIED) return 'Localisation refusée. Distances depuis le centre de Montréal.';
  return 'Position introuvable. Distances depuis le centre de Montréal.';
}

function locate(): Promise<void> {
  if (!navigator.geolocation) {
    locationError.value = 'Localisation non supportée. Distances depuis le centre de Montréal.';
    return Promise.resolve();
  }
  locating.value = true;
  return new Promise((resolve) => {
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        userLocation.value = { lat: coords.latitude, lng: coords.longitude };
        locationError.value = null;
        located = true;
        locating.value = false;
        resolve();
      },
      (error) => {
        // Keep the last known position, if any
        if (!located) locationError.value = errorMessage(error);
        locating.value = false;
        resolve();
      },
      { enableHighAccuracy: true, timeout: 10000, maximumAge: 15000 },
    );
  });
}

export function useGeolocation() {
  onMounted(() => {
    if (!located && !locating.value) locate();
  });

  return { userLocation, locationError, locating, locate };
}

export function haversineDistance(a: LatLng, b: LatLng): number {
  const R = 6371000; // Earth radius in meters
  const toRad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = toRad(b.lat - a.lat);
  const dLng = toRad(b.lng - a.lng);
  const sinLat = Math.sin(dLat / 2);
  const sinLng = Math.sin(dLng / 2);
  const h = sinLat * sinLat + Math.cos(toRad(a.lat)) * Math.cos(toRad(b.lat)) * sinLng * sinLng;
  return R * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}
