import { reactive, watch } from 'vue';
import type { Fuel } from '@/types/Vehicule';

export type SortKey = 'distance' | 'name' | 'energy' | 'brand';

const STORAGE_KEY = 'communauto_settings';

const defaults = {
  /** Meters */
  radius: 1000,
  fuel: 'all' as Fuel,
  showZones: true,
  /** Seconds between two refreshes of the radar, 0 to disable */
  refreshInterval: 60,
  sortKey: 'distance' as SortKey,
};

function load(): typeof defaults {
  try {
    return { ...defaults, ...JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}') };
  } catch {
    return { ...defaults };
  }
}

const settings = reactive(load());

watch(settings, (value) => localStorage.setItem(STORAGE_KEY, JSON.stringify(value)));

/** Search preferences, kept between launches. */
export function useSettings() {
  return settings;
}
