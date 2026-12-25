# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Git Conventions

- Always use [Conventional Commits](https://www.conventionalcommits.org/) for commit messages (e.g. `fix:`, `feat:`, `refactor:`, `docs:`, `chore:`, `style:`, `test:`, `ci:`, `build:`).

## Commands

- **Dev server:** `npm run dev` (Vite)
- **Build:** `npm run build` (runs vue-tsc type-check then vite build)
- **Preview production build:** `npm run preview`
- **Lint:** `npm run lint`
- **Android APK:** `cd APK && npm run build:apk` (JDK 21, `ANDROID_HOME` set)
- **Android unit tests:** `cd APK/android && ./gradlew testDebugUnitTest`
- **Android device tests:** `cd APK/android && ./gradlew connectedDebugAndroidTest`

## Architecture

Vue 3.5 + TypeScript 5 + Vite 6 app for browsing available Communauto (car-sharing) vehicles via the ReserveAuto API. UI labels are in French. All components use `<script setup>` syntax.

### Data Flow

`http-common.ts` configures an Axios instance pointing at `https://www.reservauto.net/`. `communautoDataService` exports functions wrapping API calls. State shared between views lives in module-level refs inside the composables (`useAuth`, `useBooking`, `useAutoBook`, `useGeolocation`, `useSettings`).

Wrap authenticated WCF calls in `withSession` (`useAuth`): on a 401 it renews the session and retries once, or flags it as expired.

### Session

The booking endpoints need the `uid`, `bid` and `mySession` cookies on `www.reservauto.net`, not the OAuth token. The customer space site gets them by calling `AuthenticationService.svc/CustomerSpaceLogin` with its access token after signing in, then sets `CustomerSpace_*_IframeIsAuthenticated` in localStorage and never calls it again while that flag is true.

- `GetAvailableVehicles` answers 200 without a session. Use `GetCurrentBooking` (401 when signed out) to check one.
- **Android** (`APK/android/.../session`): the WebView cookie jar is the only copy of the session. JS gets the customer ID, never the cookies. Capacitor deletes session cookies on every launch, so `CommunautoSession.persist()` gives them an expiry date.
- **Web:** cookies are pasted or sent by the extension, kept in `sessionStorage`, and sent as `X-WCF-Cookie`, which the Vite proxy turns into `Cookie`.

### Auto-book

On Android, `AutoBookService` (foreground service) scans and books natively, because Android freezes the WebView in the background. `AutoBooker` holds the logic and is unit tested. On the web, `useAutoBook` runs its own loop while the tab is open.

### API Endpoints

Base URL: `https://www.reservauto.net/`

**Legacy — `GetVehicleProposals`** (no auth)
`GET /WCF/LSI/LSIBookingService.svc/GetVehicleProposals`
- Optional params: `CustomerID`, `Latitude`, `Longitude`
- Response: `{ Vehicules: Vehicule[] }`
- Typed as `Vehicule` (Id, Name, ModelName, Immat, EnergyLevel, Position)

**V3 — `GetAvailableVehicles`** (no auth)
`GET /WCF/LSI/LSIBookingServiceV3.svc/GetAvailableVehicles`
- Required params: `BranchID` (1=Quebec), `LanguageID` (1=EN, 2=FR)
- Optional params: `CityID` (59=Montreal)
- Response: `{ Success: boolean, Vehicles: VehicleV3[] }`
- Typed as `VehicleV3` — richer data: CarBrand, CarColor, CarSeatNb, IsElectric, LastUseDate, LastUse (hours), BookingStatus, CarAccessories, IsVehicleReturnFlex

**Authenticated REST API** (OAuth 2.0, not currently used)
`https://restapifrontoffice.reservauto.net` — Swagger docs for Vehicle, Station, City, Branch, Rental, Customer, etc.

### Key Types

- `Vehicule` — legacy entity (GetVehicleProposals response)
- `VehicleV3` — V3 entity with full vehicle details (GetAvailableVehicles response)
- `VehiclePromotion` — promotion metadata on vehicles
- Types use named exports (`export interface`)

### Routes

- `/` — Home (landing page; redirects to `/radar` in the Android app)
- `/radar` — Leaflet map with vehicle markers, search radius and auto-book
- `/vehicules` — Vehicle list with details
- `/compte` — Sign in and out
- `/signin-callback` — Receives credentials from the browser extension

### Layout

Below 768px the navigation is a bottom tab bar and `VehicleDetail` opens as a bottom sheet; above, a top bar and a side panel.

### Legacy

`public/radar.html` is a standalone jQuery/Google Maps page (not part of the Vue app). It predates the Vue rewrite and uses JSONP for the same API.
