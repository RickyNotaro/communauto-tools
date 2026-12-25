<template>
  <div class="radar">
    <div class="radar-map-wrapper">
      <div ref="mapContainer" class="radar-map"></div>
      <button type="button" class="btn btn-light locate" :disabled="locating" aria-label="Me localiser" @click="recenter">
        <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="4" /><path d="M12 2v4M12 18v4M2 12h4M18 12h4" /></svg>
      </button>
    </div>

    <aside class="radar-panel">
      <VehicleDetail v-if="selected" :vehicle="selected" @close="selectedId = null" />

      <template v-else>
        <div v-if="locationError" class="alert alert-warning py-2 px-3 small">{{ locationError }}</div>
        <div v-if="error" class="alert alert-danger py-2 px-3 small" role="alert">{{ error }}</div>

        <div class="d-flex justify-content-between align-items-center gap-2 mb-2">
          <strong>{{ inRadius.length }} véhicule{{ inRadius.length > 1 ? 's' : '' }} à moins de {{ formatDistance(settings.radius) }}</strong>
          <FuelFilter />
        </div>

        <input
          v-model.number="settings.radius"
          type="range"
          class="form-range"
          min="100"
          max="5000"
          step="100"
          aria-label="Rayon de recherche"
          :disabled="autoBook.active"
        >

        <div v-if="isAuthenticated" class="mb-2">
          <button v-if="autoBook.active" class="btn btn-danger w-100" @click="stop">Arrêter l'auto-réservation</button>
          <button v-else class="btn btn-warning w-100" @click="startAutoBook">Réserver le premier véhicule disponible</button>
          <p v-if="autoBook.message" class="small mb-0 mt-1" :class="messageClass" role="status">{{ autoBook.message }}</p>
          <p v-else class="small text-muted mb-0 mt-1">
            Réserve automatiquement le véhicule le plus proche dans le rayon, dès qu'il y en a un.
            {{ isNative ? "Continue même si l'application est fermée, pendant 3 heures au maximum." : "Laissez l'onglet ouvert." }}
          </p>
        </div>

        <div class="list-group list-group-flush">
          <button
            v-for="v in inRadius"
            :key="v.CarId"
            type="button"
            class="list-group-item list-group-item-action d-flex justify-content-between align-items-center px-2 py-2"
            @click="select(v)"
          >
            <span>
              {{ v.CarBrand }} {{ v.CarModel }} <small class="text-muted">#{{ v.CarNo }}</small>
              <small v-if="v.IsElectric" class="text-success"> {{ v.EnergyLevel !== null ? `${v.EnergyLevel} %` : 'Électrique' }}</small>
            </span>
            <span class="badge text-bg-light">{{ formatDistance(v.distance) }}</span>
          </button>
        </div>

        <details class="mt-2">
          <summary class="small text-muted">Options</summary>
          <div class="form-check form-switch my-2">
            <input id="showZones" v-model="settings.showZones" class="form-check-input" type="checkbox">
            <label class="form-check-label" for="showZones">Afficher les zones Flex</label>
          </div>
          <label for="refreshInterval" class="form-label small mb-1">Actualiser la carte</label>
          <select id="refreshInterval" v-model.number="settings.refreshInterval" class="form-select form-select-sm">
            <option v-for="s in REFRESH_OPTIONS" :key="s" :value="s">{{ s ? `Toutes les ${s} secondes` : 'Manuellement' }}</option>
          </select>
          <button type="button" class="btn btn-sm btn-outline-primary mt-2" :disabled="loading" @click="fetchVehicles">Actualiser maintenant</button>
        </details>
      </template>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import FuelFilter from '@/components/FuelFilter.vue';
import VehicleDetail from '@/components/VehicleDetail.vue';
import { useAuth } from '@/composables/useAuth';
import { useAutoBook } from '@/composables/useAutoBook';
import { useGeolocation } from '@/composables/useGeolocation';
import { useSettings } from '@/composables/useSettings';
import { matchesFuel, useVehicles, type VehicleWithDistance } from '@/composables/useVehicles';
import { getLSIZones } from '@/services/communautoDataService';
import { formatDistance } from '@/utils/format';

const REFRESH_OPTIONS = [0, 15, 30, 60, 90];
const AUTO_BOOK_INTERVAL = 15;
const ZOOM = 15;

const settings = useSettings();
const { userLocation, locationError, locating, locate } = useGeolocation();
const { vehiclesWithDistance, loading, error, fetchVehicles } = useVehicles(userLocation);
const { isAuthenticated, isNative } = useAuth();
const { state: autoBook, start, stop } = useAutoBook();

const matching = computed(() => vehiclesWithDistance.value.filter((v) => matchesFuel(v, settings.fuel)));
const inRadius = computed(() =>
  matching.value.filter((v) => v.distance <= settings.radius).sort((a, b) => a.distance - b.distance),
);

const selectedId = ref<number | null>(null);
const selected = computed(() => vehiclesWithDistance.value.find((v) => v.CarId === selectedId.value) ?? null);

const messageClass = computed(() => {
  if (autoBook.value.active) return 'text-muted';
  return autoBook.value.status === 'BOOKED' ? 'text-success' : 'text-danger';
});

function select(v: VehicleWithDistance) {
  selectedId.value = v.CarId;
  map?.panTo([v.Latitude, v.Longitude]);
}

function startAutoBook() {
  start({
    latitude: userLocation.value.lat,
    longitude: userLocation.value.lng,
    radius: settings.radius,
    interval: AUTO_BOOK_INTERVAL,
    fuel: settings.fuel,
  });
}

// --- Refresh ---

let refreshTimer: ReturnType<typeof setInterval> | undefined;

watch(() => settings.refreshInterval, (seconds) => {
  clearInterval(refreshTimer);
  if (seconds > 0) {
    refreshTimer = setInterval(() => {
      if (!document.hidden) fetchVehicles();
    }, seconds * 1000);
  }
}, { immediate: true });

function onVisible() {
  if (!document.hidden) fetchVehicles();
}

// --- Map ---

const mapContainer = ref<HTMLElement | null>(null);
const vehicleLayer = L.layerGroup();
let map: L.Map | null = null;
let userMarker: L.CircleMarker | null = null;
let radiusCircle: L.Circle | null = null;
let zonesLayer: L.GeoJSON | null = null;
let resizeObserver: ResizeObserver | null = null;

function initMap(container: HTMLElement) {
  const center: L.LatLngTuple = [userLocation.value.lat, userLocation.value.lng];
  // Canvas: hundreds of markers as SVG nodes are slow on phones
  map = L.map(container, { preferCanvas: true, zoomControl: !L.Browser.mobile }).setView(center, ZOOM);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '&copy; OpenStreetMap contributors',
    maxZoom: 19,
  }).addTo(map);

  radiusCircle = L.circle(center, {
    radius: settings.radius,
    color: '#4285F4',
    fillOpacity: 0.08,
    weight: 1,
    interactive: false,
  }).addTo(map);
  vehicleLayer.addTo(map);
  userMarker = L.circleMarker(center, {
    radius: 8,
    fillColor: '#4285F4',
    color: '#fff',
    weight: 2,
    fillOpacity: 1,
    interactive: false,
  }).addTo(map);

  // The panel changes height with its content
  resizeObserver = new ResizeObserver(() => map?.invalidateSize());
  resizeObserver.observe(container);
}

function drawVehicles() {
  vehicleLayer.clearLayers();
  for (const v of matching.value) {
    const isSelected = v.CarId === selectedId.value;
    const near = v.distance <= settings.radius;
    L.circleMarker([v.Latitude, v.Longitude], {
      radius: isSelected ? 11 : 7,
      fillColor: near || isSelected ? (v.IsElectric ? '#0d6efd' : '#28a745') : '#999',
      color: isSelected ? '#212529' : '#fff',
      weight: isSelected ? 3 : 1,
      fillOpacity: near || isSelected ? 0.95 : 0.5,
    })
      .on('click', () => select(v))
      .addTo(vehicleLayer);
  }
}

async function loadZones() {
  try {
    const { data } = await getLSIZones();
    zonesLayer = L.geoJSON(data, {
      interactive: false,
      style: (feature) => {
        const color = `#${feature?.properties?.style?.fillColor || '4285F4'}`;
        return { fillColor: color, color, weight: 1.5, fillOpacity: 0.12, dashArray: '4 4' };
      },
    });
    toggleZones();
  } catch {
    // Zones are optional
  }
}

function toggleZones() {
  if (!map || !zonesLayer) return;
  if (settings.showZones) zonesLayer.addTo(map).bringToBack();
  else zonesLayer.remove();
}

async function recenter() {
  await locate();
  map?.setView([userLocation.value.lat, userLocation.value.lng], ZOOM);
}

watch(userLocation, ({ lat, lng }) => {
  map?.setView([lat, lng], ZOOM);
  userMarker?.setLatLng([lat, lng]);
  radiusCircle?.setLatLng([lat, lng]);
});
watch(() => settings.radius, (radius) => radiusCircle?.setRadius(radius));
watch([matching, selectedId, () => settings.radius], drawVehicles);
watch(() => settings.showZones, toggleZones);

onMounted(() => {
  initMap(mapContainer.value!);
  fetchVehicles();
  loadZones();
  document.addEventListener('visibilitychange', onVisible);
});

onUnmounted(() => {
  document.removeEventListener('visibilitychange', onVisible);
  clearInterval(refreshTimer);
  resizeObserver?.disconnect();
  map?.remove();
  map = null;
});
</script>

<style scoped>
.radar {
  display: flex;
  flex-direction: row-reverse;
  overflow: hidden;
}

.radar-map-wrapper {
  position: relative;
  flex: 1;
  min-width: 0;
  min-height: 0;
}

.radar-map {
  position: absolute;
  inset: 0;
  z-index: 0;
}

.locate {
  position: absolute;
  right: 0.75rem;
  top: 0.75rem;
  z-index: 1;
  display: flex;
  padding: 0.6rem;
  box-shadow: 0 1px 6px rgb(0 0 0 / 30%);
}

.locate svg {
  width: 1.4rem;
  height: 1.4rem;
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
}

.radar-panel {
  width: 24rem;
  padding: 1rem;
  overflow-y: auto;
  background: #fff;
}

@media (max-width: 767px) {
  .radar {
    flex-direction: column;
  }

  .radar-panel {
    width: auto;
    max-height: 48%;
    margin-top: -1rem;
    border-radius: 1rem 1rem 0 0;
    box-shadow: 0 -4px 16px rgb(0 0 0 / 15%);
    z-index: 1;
  }

  /* Keep the map attribution above the rounded panel */
  .radar-map :deep(.leaflet-bottom) {
    bottom: 1rem;
  }
}
</style>
