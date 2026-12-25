import { registerPlugin } from '@capacitor/core';

export interface Session {
  /** Customer ID, or null when signed out. The cookies stay on the native side. */
  uid: number | null;
}

interface CommunautoSessionPlugin {
  getSession(): Promise<Session>;
  /** Opens Communauto's sign-in page. */
  login(): Promise<Session>;
  /** Renews an expired session without the user, when Communauto still allows it. */
  renew(): Promise<Session>;
  logout(): Promise<void>;
}

export const CommunautoSession = registerPlugin<CommunautoSessionPlugin>('CommunautoSession');
