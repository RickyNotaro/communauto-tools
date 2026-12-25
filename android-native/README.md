# Communauto Tools for Android

Native Kotlin / Jetpack Compose app. Browse FLEX vehicles without an account; sign in
to book, cancel, or auto-book the first car that shows up around you.

## Build

Needs JDK 17+ and the Android SDK (platform 35). No API key.

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

### Installing updates without signing in again

Android refuses an update signed with a different key, and each machine (CI runners
included) has its own debug key. Uninstalling first works, but signs you out. To avoid
that, create one key and keep it:

```bash
keytool -genkeypair -keystore native.keystore -alias communauto \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 native.keystore     # value of ANDROID_KEYSTORE_BASE64
```

Add these secrets to the GitHub repository: `ANDROID_KEYSTORE_BASE64`,
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` if it
differs. Never commit the keystore.

## How sign-in works

The booking API (`www.reservauto.net/WCF/...`) only accepts session cookies. The app
gets and renews them like Communauto's own web client:

1. **Login**: OAuth 2.0 authorization code + PKCE on `foidentityprovider.reservauto.net`,
   in a WebView. The app intercepts the `signin-callback` redirect and exchanges the
   code for an access token and a refresh token.
2. **Booking session**: the access token is posted to
   `AuthenticationService.svc/CustomerSpaceLogin`, which sets the cookies.
3. **Renewal**, from cheapest to most intrusive (`SessionManager`):
   - booking call answers 401: repeat step 2 and retry the call;
   - access token about to expire: use the refresh token, then step 2;
   - refresh token refused: authorize again with `prompt=none`, which succeeds without
     any UI while the identity provider's own cookies are valid;
   - that is refused too: ask the user to sign in.

Refresh tokens are single-use. Communauto's web client considers them dead after 2 hours
unused or 12 hours in total, so a background job renews the session every hour. Network
errors never sign the user out. Tokens are encrypted with an Android Keystore key and
excluded from backups; the password is typed on Communauto's page and never seen here.

This relies on the public client of Communauto's web app, not on a documented API: a
change on their side can break it.

## API facts worth knowing

`https://www.reservauto.net/WCF/LSI/LSIBookingServiceV3.svc/js` describes the booking
service, including its enums:

| Name | Values |
|------|--------|
| `LanguageID` | 1 French, 2 English |
| `BookingStatus` | -1 error, 0 booked, **1 available**, 2 in use, 3 blocked, 4 valet |
| `VehiclePromotionType` | 1 relocation, 2 snow removal |
| `CreateBooking` `ErrorType` | see `bookingRefusal()` in `Booking.kt` |

Not documented there: the fields of the current booking (the app searches for a car id)
and the meaning of the `CarAccessories` codes (not shown).

## Auto-booking

Runs in a foreground service so it continues with the screen off, for 3 hours at most.
The search area is fixed when it starts. It is not restarted if Android kills it, so a
search never resumes on its own.
