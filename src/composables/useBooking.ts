import { ref, watch } from 'vue';
import { cancelBooking, createBooking, getCurrentBooking } from '@/services/communautoDataService';
import { SignedOutError, useAuth } from '@/composables/useAuth';
import type { VehicleV3 } from '@/types/Vehicule';

export interface Booking {
  carId: number;
  /** Known only for vehicles booked from this app */
  label: string | null;
}

interface BookingResponse {
  Success?: boolean;
  CarID?: number;
  CarId?: number;
  ErrorMessage?: string | null;
}

const { uid, withSession } = useAuth();

// Shared by every view
const current = ref<Booking | null>(null);
const busy = ref(false);
const error = ref<string | null>(null);

export function vehicleLabel(v: VehicleV3): string {
  return `#${v.CarNo} ${v.CarBrand} ${v.CarModel}`;
}

async function call(request: (uid: number) => Promise<{ data: { d?: BookingResponse } & BookingResponse }>): Promise<BookingResponse> {
  const { data } = await withSession(request);
  return data?.d ?? data ?? {};
}

async function run(action: () => Promise<void>) {
  busy.value = true;
  error.value = null;
  try {
    await action();
  } catch (e) {
    error.value = e instanceof SignedOutError ? e.message : 'Communauto ne répond pas. Vérifiez votre connexion.';
  } finally {
    busy.value = false;
  }
}

/** Asks Communauto which vehicle is booked. Also tells whether the session still works. */
async function refresh() {
  try {
    const data = await call(getCurrentBooking);
    const carId = data.Success ? (data.CarID ?? data.CarId) : undefined;
    if (!carId) current.value = null;
    else if (current.value?.carId !== carId) current.value = { carId, label: null };
  } catch {
    // Signed out (the session banner says so) or offline: keep what we know.
  }
}

function book(vehicle: VehicleV3) {
  return run(async () => {
    const data = await call((id) => createBooking(id, vehicle.CarId));
    if (data.Success) current.value = { carId: vehicle.CarId, label: vehicleLabel(vehicle) };
    else error.value = data.ErrorMessage || 'La réservation a échoué.';
  });
}

function cancel() {
  return run(async () => {
    const data = await call((id) => cancelBooking(id));
    if (data.Success) current.value = null;
    else error.value = data.ErrorMessage || "L'annulation a échoué.";
  });
}

watch(uid, (id) => {
  error.value = null;
  if (id === null) current.value = null;
  else refresh();
}, { immediate: true });

// The booking may have ended, or been made, outside of this page
document.addEventListener('visibilitychange', () => {
  if (!document.hidden && uid.value !== null && !busy.value) refresh();
});

export function useBooking() {
  return { current, busy, error, refresh, book, cancel };
}
