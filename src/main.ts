import { createApp } from 'vue';
import App from './App.vue';
import router from './router';
import 'bootstrap/dist/css/bootstrap.min.css';
import { useAuth } from '@/composables/useAuth';

// The session check does not block the first screen, which works signed out
useAuth().initNativeAuth();

createApp(App).use(router).mount('#app');
