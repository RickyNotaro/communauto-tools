# Communauto Tools

> Browse, locate, and book Communauto car-sharing vehicles in Montreal — in real time.

Communauto Tools is a fast, lightweight web app that connects to the ReserveAuto API to give you a better experience finding and reserving Communauto vehicles.

> **Note:** The web version only works locally (`npm run dev`). Communauto's API blocks requests from Cloudflare Workers and corsproxy.io, so a hosted build cannot reach the ReserveAuto endpoints. The [Android app](#android-app) has no such limit: it calls Communauto directly.

## Features

### Vehicle List
- View all available vehicles in real time
- Search by number, brand, model or plate
- Sort by **distance**, battery level, vehicle number, or brand
- One-click booking and cancellation

![Véhicules Libres](public/libre.png)

### Radar (Map View)
- Interactive **OpenStreetMap** with vehicle markers
- See your current position and configurable search radius
- Color-coded markers (green = gas, blue = electric, grey = outside the radius)
- Flex zone overlay (GeoJSON)
- **Auto-refresh** (15–90 s intervals)
- **Auto-book** — automatically reserve the first vehicle that appears in your radius

![Radar](public/radar.png)

### Authentication
- **Android:** sign in on Communauto's own page, inside the app. The session is renewed on its own for as long as Communauto allows it.
- **Web:** session cookies sent by the browser extension or pasted by hand, kept in `sessionStorage` (cleared on tab close)

## Android App

Download the APK from the [releases](https://github.com/RickyNotaro/communauto-tools/releases). It wraps the web app with [Capacitor](https://capacitorjs.com) and adds what a web page cannot do:

- **Sign-in screen** that closes by itself once the session is ready. Your password is typed on Communauto's site and never seen by the app.
- **Auto-book in the background:** a foreground service scans every 15 seconds, even with the app closed, and notifies you when a vehicle is booked. It stops after 3 hours.

### Build it

Requires JDK 21 and the Android SDK (platform 36).

```bash
npm ci
cd APK && npm ci
npm run build:apk    # APK/android/app/build/outputs/apk/debug/app-debug.apk
```

### Test it

```bash
cd APK/android
./gradlew testDebugUnitTest             # booking logic
./gradlew connectedDebugAndroidTest     # sign-in, on an emulator or a device, against a fake Communauto
```

### Signing

Android only installs an update signed with the same key as the installed app. Create a key once, and keep a copy of it:

```bash
keytool -genkeypair -keystore release.keystore -alias communauto -keyalg RSA -keysize 4096 -validity 10000
```

Then add these repository secrets: `ANDROID_KEYSTORE_BASE64` (`base64 -w0 release.keystore`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. Without them, the workflow still builds an APK, but it has to be uninstalled before installing the next one.

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Framework | Vue 3.5 + TypeScript 5 |
| Build | Vite 6 |
| Maps | Leaflet 1.9 |
| HTTP | Axios 1.7 |
| Styling | Bootstrap 5.3 + SCSS |
| Android | Capacitor 8 + Java 21 |
| CORS Proxy | Cloudflare Workers (optional) |

## Getting Started

### Prerequisites

- Node.js 18+
- npm 9+

### Install & Run

```bash
# Install dependencies
npm install

# Start dev server (http://localhost:5173)
npm run dev
```

### Build for Production

```bash
npm run build
npm run preview   # preview the production build locally
```

### Lint

```bash
npm run lint
```

## CORS Proxy (Cloudflare Worker)

In production, a Cloudflare Worker proxies requests to the ReserveAuto API with proper CORS headers.

```bash
cd workers/cors-proxy
npm install
npm run dev       # local development
npm run deploy    # deploy to Cloudflare
```

After deploying, set `VITE_CORS_PROXY_URL` in `.env.production`:

```
VITE_CORS_PROXY_URL=https://communauto-cors-proxy.<your-subdomain>.workers.dev
```

The worker supports `ALLOWED_ORIGIN` (comma-separated) and `TARGET_HOST` configuration via `wrangler.toml` or the Cloudflare dashboard.

## Project Structure

```
src/
├── views/                    # Home, Radar, VehiculeList, Account
├── components/               # Vehicle details, status banner, fuel filter
├── composables/
│   ├── useAuth.ts            # Session: sign-in, renewal, expiry
│   ├── useBooking.ts         # Current booking
│   ├── useAutoBook.ts        # Auto-book (Android service or web loop)
│   ├── useVehicles.ts        # Vehicle fetching & distance calc
│   ├── useGeolocation.ts     # User position
│   └── useSettings.ts        # Saved preferences
├── native/                   # Types of the Android plugins
├── services/                 # ReserveAuto API client
└── router/                   # Vue Router config

APK/android/app/src/main/java/com/communauto/tools/
├── session/                  # Sign-in screen, silent renewal, cookies
└── autobook/                 # Foreground service, booking logic
```

## License

[AGPL-3.0](LICENSE)
