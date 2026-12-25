import { ref } from 'vue';
import { Capacitor } from '@capacitor/core';
import { createBooking, getAvailableVehicles } from '@/services/communautoDataService';
import { SignedOutError, useAuth } from '@/composables/useAuth';
import { useBooking, vehicleLabel } from '@/composables/useBooking';
import { matchesFuel } from '@/composables/useVehicles';
import { haversineDistance } from '@/composables/useGeolocation';
import { AutoBook, type AutoBookRequest, type AutoBookState } from '@/native/autoBook';
import type { VehicleV3 } from '@/types/Vehicule';

const isNative = Capacitor.isNativePlatform();
const { withSession, markExpired } = useAuth();
const { refresh: refreshBooking } = useBooking();

// Shared by every view
const state = ref<AutoBookState>({ active: false, scans: 0, status: null, message: null });

function setState(next: AutoBookState) {
  state.value = next;
  if (next.status === 'BOOKED') refreshBooking();
  if (next.status === 'SIGNED_OUT') markExpired();
}

// --- Android: a foreground service scans and books, even when the app is closed ---

if (isNative) {
  AutoBook.addListener('stateChange', setState);
  AutoBook.getState().then((current) => {
    if (current.active) state.value = current;
  });
}

// --- Web: a loop in the page, which only runs while the tab is open ---

let timer: ReturnType<typeof setTimeout> | undefined;

function searching(message: string): AutoBookState {
  return { active: true, scans: state.value.scans, status: 'SEARCHING', message };
}

async function scan(request: AutoBookRequest): Promise<AutoBookState> {
  const center = { lat: request.latitude, lng: request.longitude };
  let vehicles: VehicleV3[];
  try {
    vehicles = (await getAvailableVehicles()).data.d.Vehicles;
  } catch {
    return searching('Erreur réseau, nouvel essai au prochain scan');
  }

  const candidates = vehicles
    .filter((v) => matchesFuel(v, request.fuel))
    .map((vehicle) => ({ vehicle, distance: haversineDistance(center, { lat: vehicle.Latitude, lng: vehicle.Longitude }) }))
    .filter((c) => c.distance <= request.radius)
    .sort((a, b) => a.distance - b.distance);

  for (const { vehicle, distance } of candidates) {
    const response = await withSession((uid) => createBooking(uid, vehicle.CarId));
    const data = response.data?.d ?? response.data;
    if (data?.Success) {
      const message = `${vehicleLabel(vehicle)}, à ${Math.round(distance)} m`;
      return { active: false, scans: state.value.scans, status: 'BOOKED', message };
    }
    // 3: booking limit reached on this vehicle, the next one may work
    if (data?.ErrorType !== 3) throw new Error(data?.ErrorMessage || 'Réservation refusée par Communauto');
  }
  return searching(`Scan ${state.value.scans} : aucun véhicule réservable à moins de ${request.radius} m`);
}

async function runScan(request: AutoBookRequest) {
  state.value.scans++;
  let next: AutoBookState;
  try {
    next = await scan(request);
  } catch (e) {
    const status = e instanceof SignedOutError ? 'SIGNED_OUT' : 'FAILED';
    next = { active: false, scans: state.value.scans, status, message: e instanceof Error ? e.message : 'Erreur réseau' };
  }
  if (!state.value.active) return; // Stopped meanwhile
  setState(next);
  if (next.active) timer = setTimeout(() => runScan(request), request.interval * 1000);
}

async function start(request: AutoBookRequest) {
  if (state.value.active) return;
  if (isNative) {
    state.value = await AutoBook.start(request);
    return;
  }
  state.value = { active: true, scans: 0, status: 'SEARCHING', message: 'Démarrage…' };
  await runScan(request);
}

async function stop() {
  clearTimeout(timer);
  if (isNative) await AutoBook.stop();
  state.value = { active: false, scans: state.value.scans, status: null, message: null };
}

export function useAutoBook() {
  return { state, start, stop };
}
