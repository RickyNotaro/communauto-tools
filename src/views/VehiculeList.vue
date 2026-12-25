<template>
  <div class="vehicle-list">
    <div class="vehicle-list-main">
      <div class="toolbar">
        <input v-model="search" type="search" class="form-control" placeholder="Numéro, marque ou modèle" aria-label="Rechercher">
        <div class="d-flex gap-2 align-items-center mt-2">
          <FuelFilter />
          <select v-model="settings.sortKey" class="form-select form-select-sm ms-auto w-auto" aria-label="Trier par">
            <option value="distance">Distance</option>
            <option value="energy">Batterie</option>
            <option value="brand">Marque</option>
            <option value="name">Numéro</option>
          </select>
          <button type="button" class="btn btn-sm btn-outline-primary" :disabled="loading" aria-label="Actualiser" @click="refresh">↻</button>
        </div>
        <div v-if="locationError" class="small text-warning-emphasis mt-2">{{ locationError }}</div>
        <div class="small text-muted mt-2">
          {{ loading && !vehicles.length ? 'Chargement…' : `${filtered.length} véhicule${filtered.length > 1 ? 's' : ''}` }}
        </div>
      </div>

      <div v-if="error" class="alert alert-danger mx-3" role="alert">{{ error }}</div>

      <div class="list-group list-group-flush">
        <button
          v-for="v in visible"
          :key="v.CarId"
          type="button"
          class="list-group-item list-group-item-action"
          :class="{ 'is-selected': selectedId === v.CarId }"
          @click="selectedId = v.CarId"
        >
          <div class="d-flex justify-content-between align-items-center">
            <strong>{{ v.CarBrand }} {{ v.CarModel }}</strong>
            <span class="badge text-bg-light">{{ formatDistance(v.distance) }}</span>
          </div>
          <small class="text-muted">
            #{{ v.CarNo }} · {{ formatColor(v.CarColor) }}
            <span v-if="v.IsElectric" class="text-success">
              · {{ v.EnergyLevel !== null ? `Électrique ${v.EnergyLevel} %` : 'Électrique' }}
            </span>
          </small>
        </button>
      </div>
      <button v-if="visible.length < filtered.length" type="button" class="btn btn-link w-100 py-3" @click="limit += PAGE_SIZE">
        Afficher plus
      </button>
    </div>

    <aside v-if="selected" class="vehicle-list-detail">
      <VehicleDetail :vehicle="selected" @close="selectedId = null" />
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import FuelFilter from '@/components/FuelFilter.vue';
import VehicleDetail from '@/components/VehicleDetail.vue';
import { useGeolocation } from '@/composables/useGeolocation';
import { useSettings } from '@/composables/useSettings';
import { matchesFuel, useVehicles } from '@/composables/useVehicles';
import { formatColor, formatDistance } from '@/utils/format';

const PAGE_SIZE = 50;

const settings = useSettings();
const { userLocation, locationError, locate } = useGeolocation();
const { vehicles, vehiclesWithDistance, loading, error, fetchVehicles } = useVehicles(userLocation);

const search = ref('');
const limit = ref(PAGE_SIZE);
const selectedId = ref<number | null>(null);
const selected = computed(() => vehiclesWithDistance.value.find((v) => v.CarId === selectedId.value) ?? null);

const filtered = computed(() => {
  const query = search.value.trim().toLowerCase();
  const list = vehiclesWithDistance.value
    .filter((v) => matchesFuel(v, settings.fuel))
    .filter((v) => !query || `${v.CarNo} ${v.CarBrand} ${v.CarModel} ${v.CarPlate}`.toLowerCase().includes(query));

  return list.sort((a, b) => {
    switch (settings.sortKey) {
      case 'name': return a.CarNo - b.CarNo;
      case 'energy': return (b.EnergyLevel ?? -1) - (a.EnergyLevel ?? -1) || a.distance - b.distance;
      case 'brand': return `${a.CarBrand} ${a.CarModel}`.localeCompare(`${b.CarBrand} ${b.CarModel}`) || a.distance - b.distance;
      default: return a.distance - b.distance;
    }
  });
});

const visible = computed(() => filtered.value.slice(0, limit.value));

watch([search, () => settings.fuel, () => settings.sortKey], () => { limit.value = PAGE_SIZE; });

function refresh() {
  fetchVehicles();
  locate();
}

onMounted(fetchVehicles);
</script>

<style scoped>
.vehicle-list {
  display: flex;
  overflow: hidden;
}

.vehicle-list-main {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
}

.toolbar {
  position: sticky;
  top: 0;
  z-index: 2;
  padding: 0.75rem 1rem;
  background: #fff;
  border-bottom: 1px solid #dee2e6;
}

.is-selected {
  background: #e7f1ff;
}

.vehicle-list-detail {
  width: 24rem;
  padding: 1rem;
  overflow-y: auto;
  border-left: 1px solid #dee2e6;
}

@media (max-width: 767px) {
  .vehicle-list {
    flex-direction: column;
  }

  .vehicle-list-main {
    min-height: 0;
  }

  .vehicle-list-detail {
    width: auto;
    max-height: 60%;
    border-left: 0;
    border-radius: 1rem 1rem 0 0;
    box-shadow: 0 -4px 16px rgb(0 0 0 / 15%);
    z-index: 3;
  }
}
</style>
