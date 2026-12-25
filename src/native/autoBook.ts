import { registerPlugin, type PluginListenerHandle } from '@capacitor/core';
import type { Fuel } from '@/types/Vehicule';

export type AutoBookStatus = 'SEARCHING' | 'BOOKED' | 'SIGNED_OUT' | 'FAILED';

export interface AutoBookState {
  active: boolean;
  scans: number;
  status: AutoBookStatus | null;
  message: string | null;
}

export interface AutoBookRequest {
  latitude: number;
  longitude: number;
  /** Meters */
  radius: number;
  /** Seconds */
  interval: number;
  fuel: Fuel;
}

interface AutoBookPlugin {
  start(request: AutoBookRequest): Promise<AutoBookState>;
  stop(): Promise<void>;
  getState(): Promise<AutoBookState>;
  addListener(event: 'stateChange', listener: (state: AutoBookState) => void): Promise<PluginListenerHandle>;
}

export const AutoBook = registerPlugin<AutoBookPlugin>('AutoBook');
