<template>
  <div class="btn-group btn-group-sm" role="group" aria-label="Type de véhicule">
    <button
      v-for="option in options"
      :key="option.value"
      type="button"
      class="btn"
      :class="settings.fuel === option.value ? 'btn-primary' : 'btn-outline-primary'"
      :aria-pressed="settings.fuel === option.value"
      @click="settings.fuel = option.value"
    >{{ option.label }}</button>
  </div>
</template>

<script setup lang="ts">
import { useSettings } from '@/composables/useSettings';
import type { Fuel } from '@/types/Vehicule';

const settings = useSettings();
const options: { value: Fuel; label: string }[] = [
  { value: 'all', label: 'Tous' },
  { value: 'electric', label: 'Électrique' },
  { value: 'gas', label: 'Essence' },
];
</script>
