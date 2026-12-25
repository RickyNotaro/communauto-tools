import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.communauto.tools',
  appName: 'Communauto Tools',
  webDir: '../dist',
  // Capacitor logs every cookie it stores, session included. Set CAP_LOGS=1 to debug.
  loggingBehavior: process.env.CAP_LOGS ? 'debug' : 'none',
  plugins: {
    // Sends API calls natively: no CORS, and the cookies of the WebView jar are attached
    CapacitorHttp: {
      enabled: true,
    },
    // Dark icons: the app has no dark theme
    SystemBars: {
      style: 'LIGHT',
    },
  },
  server: {
    androidScheme: 'https',
    // No allowNavigation: Communauto's pages open in LoginActivity, away from the plugins
  },
};

export default config;
