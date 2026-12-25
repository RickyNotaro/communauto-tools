import { ref, computed, watch } from 'vue';
import { isAxiosError } from 'axios';
import { Capacitor } from '@capacitor/core';
import { Preferences } from '@capacitor/preferences';
import { setRestApiToken, setWcfCookies } from '@/http-common';
import { checkHashForCredentials } from '@/composables/useOAuth';
import { CommunautoSession } from '@/native/communautoSession';

const isNative = Capacitor.isNativePlatform();

const TOKEN_KEY = 'communauto_access_token';
const COOKIES_KEY = 'communauto_wcf_cookies';

// Web only. On Android the session lives in the native cookie jar (see CommunautoSession.java)
// and the app only knows the customer ID.
const accessToken = ref<string | null>(isNative ? null : sessionStorage.getItem(TOKEN_KEY));
const wcfCookies = ref<string | null>(isNative ? null : sessionStorage.getItem(COOKIES_KEY));
const nativeUid = ref<number | null>(null);

/** Customer ID, required by every booking call. */
const uid = computed<number | null>(() => {
  if (isNative) return nativeUid.value;
  const match = wcfCookies.value?.match(/(?:^|[;\s])uid=(\d+)/);
  return match ? parseInt(match[1]) : null;
});

const isAuthenticated = computed(() => uid.value !== null || !!accessToken.value);

/** True when a session was lost, as opposed to never having signed in. */
const sessionExpired = ref(false);

/** Thrown when a call needs a session and there is none left. */
export class SignedOutError extends Error {
  constructor() {
    super('Session expirée. Reconnectez-vous.');
  }
}

interface LoginCredentials {
  accessToken?: string;
  cookies?: string;
}

/** Web sign-in, with credentials pasted by the user or sent by the browser extension. */
function login(creds: LoginCredentials) {
  if (creds.accessToken?.trim()) {
    accessToken.value = creds.accessToken.trim();
    sessionStorage.setItem(TOKEN_KEY, accessToken.value);
  }
  if (creds.cookies?.trim()) {
    wcfCookies.value = creds.cookies.trim();
    sessionStorage.setItem(COOKIES_KEY, wcfCookies.value);
  }
  sessionExpired.value = false;
}

/** Android sign-in, on Communauto's own page. Returns false when the user backs out. */
async function loginNative(): Promise<boolean> {
  nativeUid.value = (await CommunautoSession.login()).uid;
  if (nativeUid.value === null) return false;
  sessionExpired.value = false;
  return true;
}

async function logout() {
  if (isNative) await CommunautoSession.logout();
  forgetSession();
  sessionExpired.value = false;
}

function forgetSession() {
  nativeUid.value = null;
  accessToken.value = null;
  wcfCookies.value = null;
  sessionStorage.removeItem(TOKEN_KEY);
  sessionStorage.removeItem(COOKIES_KEY);
}

/** Called when the API rejects the session and it could not be renewed. */
function markExpired() {
  forgetSession();
  sessionExpired.value = true;
}

async function renew(): Promise<boolean> {
  if (!isNative) return false;
  nativeUid.value = (await CommunautoSession.renew()).uid;
  return nativeUid.value !== null;
}

/**
 * Runs an authenticated WCF call. If the session has expired, renews it and tries once more.
 * Safe for bookings too: a 401 means the request was not processed.
 */
async function withSession<T>(request: (uid: number) => Promise<T>): Promise<T> {
  if (uid.value !== null) {
    try {
      return await request(uid.value);
    } catch (e) {
      if (!isAxiosError(e) || e.response?.status !== 401) throw e;
    }
  }
  if (!(await renew()) || uid.value === null) {
    markExpired();
    throw new SignedOutError();
  }
  return request(uid.value);
}

/**
 * Check URL hash for credentials on load (from extension redirect).
 * Returns true if credentials were found and applied.
 */
function tryLoginFromHash(): boolean {
  const creds = checkHashForCredentials();
  if (!creds) return false;
  login({ cookies: creds.cookies, accessToken: creds.token });
  return true;
}

/** Reads the session left by a previous launch. */
async function initNativeAuth() {
  if (!isNative) return;
  nativeUid.value = (await CommunautoSession.getSession()).uid;
  // Versions up to 0.0.4 kept a copy of the cookies here.
  await Preferences.remove({ key: TOKEN_KEY });
  await Preferences.remove({ key: COOKIES_KEY });
}

// Sync credentials to axios whenever they change
watch(accessToken, setRestApiToken, { immediate: true });
watch(wcfCookies, setWcfCookies, { immediate: true });

export function useAuth() {
  return {
    uid,
    isAuthenticated,
    sessionExpired,
    isNative,
    login,
    loginNative,
    tryLoginFromHash,
    initNativeAuth,
    markExpired,
    withSession,
    logout,
  };
}
