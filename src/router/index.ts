import { createRouter, createWebHistory, createWebHashHistory } from 'vue-router';
import { Capacitor } from '@capacitor/core';
import Home from '../views/Home.vue';

const isNative = Capacitor.isNativePlatform();

const router = createRouter({
  history: isNative
    ? createWebHashHistory()
    : createWebHistory(import.meta.env.BASE_URL),
  routes: [
    // The landing page presents the project, which is useless once the app is installed
    isNative
      ? { path: '/', redirect: '/radar' }
      : { path: '/', name: 'Home', component: Home },
    {
      path: '/vehicules',
      name: 'VehiculeList',
      component: () => import('../views/VehiculeList.vue'),
    },
    {
      path: '/radar',
      name: 'Radar',
      component: () => import('../views/Radar.vue'),
    },
    {
      path: '/signin-callback',
      name: 'SigninCallback',
      component: () => import('../views/SigninCallback.vue'),
    },
    {
      path: '/compte',
      name: 'Account',
      component: () => import('../views/Account.vue'),
    },
  ],
});

export default router;
