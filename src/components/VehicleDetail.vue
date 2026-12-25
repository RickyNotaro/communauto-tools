<template>
  <section class="vehicle-detail" aria-label="Véhicule sélectionné">
    <header class="d-flex align-items-start gap-2">
      <div class="flex-grow-1">
        <h2 class="h5 mb-1">{{ vehicle.CarBrand }} {{ vehicle.CarModel }}</h2>
        <div class="text-muted small">
          #{{ vehicle.CarNo }} · {{ vehicle.CarPlate }} · {{ formatColor(vehicle.CarColor) }} · {{ vehicle.CarSeatNb }} places
        </div>
      </div>
      <button type="button" class="btn-close" aria-label="Fermer" @click="emit('close')"></button>
    </header>

    <div class="d-flex flex-wrap gap-2 my-2">
      <span class="badge text-bg-primary">{{ formatDistance(vehicle.distance) }}</span>
      <span v-if="vehicle.IsElectric" class="badge text-bg-success">
        Électrique<template v-if="vehicle.EnergyLevel !== null"> · {{ vehicle.EnergyLevel }} %</template>
      </span>
      <span v-if="vehicle.isPromo" class="badge text-bg-warning">Promo</span>
      <span class="badge text-bg-light">Utilisé {{ formatLastUse(vehicle.LastUse) }}</span>
    </div>

    <div class="d-flex gap-2">
      <button v-if="isAuthenticated" class="btn btn-success flex-fill" :disabled="busy || isBooked" @click="book(vehicle)">
        {{ isBooked ? 'Réservé' : busy ? 'Réservation…' : 'Réserver' }}
      </button>
      <router-link v-else to="/compte" class="btn btn-success flex-fill">Se connecter pour réserver</router-link>
      <a class="btn btn-outline-primary" :href="directionsUrl" target="_blank" rel="noopener noreferrer">Itinéraire</a>
    </div>
    <div v-if="error" class="alert alert-danger py-2 px-3 small mt-2 mb-0" role="alert">{{ error }}</div>

    <details class="mt-2">
      <summary class="small text-muted">Plus de détails</summary>
      <table class="table table-sm small mt-2 mb-0">
        <tbody>
          <tr><th>Accessoires</th><td>{{ formatAccessories(vehicle.CarAccessories) }}</td></tr>
          <tr><th>Dernière utilisation</th><td>{{ formatDate(vehicle.LastUseDate) }}</td></tr>
          <tr v-for="(promo, i) in vehicle.VehiclePromotions ?? []" :key="i">
            <th>Promotion</th>
            <td>Type {{ promo.VehiclePromotionType }}<template v-if="promo.EndDate">, jusqu'au {{ formatDate(promo.EndDate) }}</template></td>
          </tr>
          <tr><th>NIV</th><td>{{ vehicle.CarVin }}</td></tr>
          <tr><th>ID</th><td>{{ vehicle.CarId }}</td></tr>
          <tr v-for="(value, key) in extraDetails" :key="key"><th>{{ key }}</th><td>{{ value }}</td></tr>
        </tbody>
      </table>
    </details>
  </section>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { getCarDetails } from '@/services/communautoDataService';
import { useAuth } from '@/composables/useAuth';
import { useBooking } from '@/composables/useBooking';
import type { VehicleWithDistance } from '@/composables/useVehicles';
import { formatAccessories, formatColor, formatDate, formatDistance, formatLastUse } from '@/utils/format';

const props = defineProps<{ vehicle: VehicleWithDistance }>();
const emit = defineEmits<{ close: [] }>();

const { isAuthenticated } = useAuth();
const { current, busy, error, book } = useBooking();

const isBooked = computed(() => current.value?.carId === props.vehicle.CarId);
const directionsUrl = computed(
  () => `https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=${props.vehicle.Latitude},${props.vehicle.Longitude}`,
);

// More fields, only for signed-in users
const extraDetails = ref<Record<string, unknown>>({});

watch(
  () => [props.vehicle.CarId, isAuthenticated.value] as const,
  async ([carId, signedIn], previous) => {
    if (previous && previous[0] !== carId) error.value = null;
    extraDetails.value = {};
    if (!signedIn) return;
    try {
      const { data } = await getCarDetails(carId);
      const details = data?.d ?? data;
      if (carId === props.vehicle.CarId && details?.Success) extraDetails.value = details.Car ?? {};
    } catch {
      // Optional
    }
  },
  { immediate: true },
);
</script>
