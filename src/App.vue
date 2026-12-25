<template>
  <nav class="app-nav" aria-label="Navigation principale">
    <router-link to="/" class="app-brand">Communauto Tools</router-link>
    <router-link to="/radar">
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 21.7C17.3 17 20 13 20 10a8 8 0 1 0-16 0c0 3 2.7 7 8 11.7z" /><circle cx="12" cy="10" r="3" /></svg>
      Radar
    </router-link>
    <router-link to="/vehicules">
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16" /></svg>
      Véhicules
    </router-link>
    <router-link to="/compte">
      <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="8" r="4" /><path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7" /></svg>
      {{ isAuthenticated ? 'Compte' : 'Connexion' }}
    </router-link>
  </nav>
  <main class="app-main">
    <StatusBanner />
    <router-view class="app-view" />
  </main>
</template>

<script setup lang="ts">
import StatusBanner from '@/components/StatusBanner.vue';
import { useAuth } from '@/composables/useAuth';

const { isAuthenticated } = useAuth();
</script>

<style lang="scss">
:root {
  // Set by Capacitor on Android, by the browser elsewhere
  --inset-top: var(--safe-area-inset-top, env(safe-area-inset-top, 0px));
  --inset-bottom: var(--safe-area-inset-bottom, env(safe-area-inset-bottom, 0px));
}

html,
body,
#app {
  height: 100%;
}

#app {
  display: flex;
  flex-direction: column;
  color: #2c3e50;
}

.app-nav {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.5rem 1rem;
  background: #fff;
  border-bottom: 1px solid #dee2e6;
  z-index: 1000;

  a {
    display: flex;
    align-items: center;
    gap: 0.4rem;
    padding: 0.4rem 0.8rem;
    border-radius: 0.5rem;
    color: #5c6b7a;
    font-weight: 600;
    text-decoration: none;

    &.router-link-active:not(.app-brand) {
      color: #0a58ca;
      background: #e7f1ff;
    }
  }

  .app-brand {
    margin-right: auto;
    padding-left: 0;
    color: #0a58ca;
  }

  svg {
    width: 1.25rem;
    height: 1.25rem;
    fill: none;
    stroke: currentColor;
    stroke-width: 2;
    stroke-linecap: round;
    stroke-linejoin: round;
  }
}

.app-main {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.app-view {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

// Phones: tab bar at the bottom, within reach of the thumb
@media (max-width: 767px) {
  #app {
    flex-direction: column-reverse;
  }

  .app-nav {
    gap: 0;
    padding: 0.25rem 0.5rem calc(0.25rem + var(--inset-bottom));
    border-top: 1px solid #dee2e6;
    border-bottom: 0;

    a {
      flex: 1;
      flex-direction: column;
      gap: 0.1rem;
      padding: 0.35rem;
      font-size: 0.75rem;
    }

    .app-brand {
      display: none;
    }
  }

  .app-main {
    padding-top: var(--inset-top);
  }
}
</style>
