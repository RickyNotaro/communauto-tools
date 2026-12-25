<template>
  <div class="account">
    <div class="account-card">
      <template v-if="isAuthenticated">
        <h1 class="h4">Connecté</h1>
        <p v-if="uid" class="text-muted">Client n° {{ uid }}</p>
        <button class="btn btn-outline-danger w-100" :disabled="busy" @click="signOut">Se déconnecter</button>
      </template>

      <template v-else>
        <h1 class="h4">Connexion à Communauto</h1>
        <p class="text-muted">La connexion sert à réserver. Les véhicules restent visibles sans compte.</p>

        <template v-if="isNative">
          <button class="btn btn-primary btn-lg w-100" :disabled="busy" @click="signIn">
            {{ busy ? 'Connexion…' : 'Se connecter' }}
          </button>
          <p class="small text-muted mt-3 mb-0">
            La page de connexion est celle de Communauto : votre mot de passe n'est jamais vu ni enregistré par cette application.
          </p>
        </template>

        <template v-else>
          <h2 class="h6">Avec l'extension Chrome</h2>
          <ol class="small text-muted">
            <li>Installez l'extension <strong>Communauto Auth Bridge</strong></li>
            <li>Connectez-vous sur
              <a href="https://quebec.client.reservauto.net/bookCar" target="_blank" rel="noopener noreferrer">quebec.client.reservauto.net</a>
            </li>
            <li>Cliquez sur l'extension &rarr; <strong>Envoyer vers Communauto Tools</strong></li>
          </ol>

          <details>
            <summary class="small text-muted">Connexion manuelle (cookies)</summary>
            <form class="mt-2" @submit.prevent="submitCookies">
              <ol class="small text-muted">
                <li>Connectez-vous sur
                  <a href="https://quebec.client.reservauto.net" target="_blank" rel="noopener noreferrer">quebec.client.reservauto.net</a>
                </li>
                <li>DevTools (F12) &rarr; onglet <strong>Réseau</strong> &rarr; recharger la page (F5)</li>
                <li>Filtrer par <code>reservauto</code>, trouver la requête <code>CustomerSpaceLogin</code></li>
                <li>Onglet Cookies &rarr; <strong>Response Cookies</strong> &rarr; assembler les valeurs</li>
              </ol>
              <label for="cookies" class="form-label small fw-bold">Cookies</label>
              <textarea
                id="cookies"
                v-model="cookies"
                class="form-control form-control-sm"
                rows="3"
                placeholder="uid=...; bid=1; mySession=...; cf_clearance=..."
              ></textarea>
              <div v-if="cookiesError" class="text-danger small mt-1" role="alert">{{ cookiesError }}</div>
              <label for="token" class="form-label small fw-bold mt-2">Jeton REST API (optionnel)</label>
              <textarea
                id="token"
                v-model="token"
                class="form-control form-control-sm"
                rows="2"
                placeholder="Local Storage → oidc.user: → access_token"
              ></textarea>
              <button class="btn btn-primary w-100 mt-3" :disabled="!cookies.trim()">Connecter</button>
            </form>
          </details>
        </template>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { useAuth } from '@/composables/useAuth';

const router = useRouter();
const { uid, isAuthenticated, isNative, login, loginNative, logout } = useAuth();

const busy = ref(false);
const cookies = ref('');
const token = ref('');
const cookiesError = ref<string | null>(null);

async function signIn() {
  busy.value = true;
  try {
    if (await loginNative()) router.push('/radar');
  } finally {
    busy.value = false;
  }
}

async function signOut() {
  busy.value = true;
  try {
    await logout();
  } finally {
    busy.value = false;
  }
}

function submitCookies() {
  if (!/(?:^|[;\s])uid=\d+/.test(cookies.value)) {
    cookiesError.value = 'Le cookie uid est manquant : sans lui, impossible de réserver.';
    return;
  }
  cookiesError.value = null;
  login({ cookies: cookies.value, accessToken: token.value });
  cookies.value = '';
  token.value = '';
  router.push('/radar');
}
</script>

<style scoped>
.account {
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding: 2rem 1rem;
}

.account-card {
  width: 100%;
  max-width: 420px;
}
</style>
