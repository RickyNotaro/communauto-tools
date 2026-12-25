<template>
  <div v-if="sessionExpired" class="status-banner text-bg-warning" role="status">
    <span class="flex-grow-1">Votre session Communauto a expiré.</span>
    <router-link to="/compte" class="btn btn-sm btn-dark">Se reconnecter</router-link>
  </div>
  <div v-else-if="current" class="status-banner text-bg-success" role="status">
    <span class="flex-grow-1">Réservation active : {{ current.label ?? `véhicule ${current.carId}` }}</span>
    <button class="btn btn-sm btn-light" :disabled="busy" @click="confirmCancel">Annuler</button>
  </div>
</template>

<script setup lang="ts">
import { useAuth } from '@/composables/useAuth';
import { useBooking } from '@/composables/useBooking';

const { sessionExpired } = useAuth();
const { current, busy, cancel } = useBooking();

function confirmCancel() {
  if (window.confirm('Annuler votre réservation ?')) cancel();
}
</script>

<style scoped>
.status-banner {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.5rem 1rem;
  font-size: 0.9rem;
}
</style>
