# AeroPhone Cockpit 2.8.8 — APK + AAB

The GitHub Actions workflow `.github/workflows/import-and-build.yml` builds:
- signed release APK (`assembleRelease`)
- signed Android App Bundle (`bundleRelease`), for Google Play Console

## Permanent signing key (required)

Configure these repository Actions secrets before running the workflow:

- `AEROPHONE_KEYSTORE_BASE64`: Base64 encoding of the existing permanent `.jks` upload keystore.
- `AEROPHONE_STORE_PASSWORD`: keystore password.
- `AEROPHONE_KEY_PASSWORD`: private-key password (may equal the store password).
- The key alias is fixed to `aerophone`.

The workflow validates the keystore and stops if the key is missing or invalid. It never creates or replaces a signing key. Keep a secure backup of the original keystore and passwords. The same key must be used for every future update unless Google Play App Signing has been configured with a separate upload key.

The keystore and passwords are intentionally NOT included in this ZIP.

## AdMob compatibility

Google Mobile Ads SDK is set to 23.6.0 and UMP to 3.2.0 to avoid the Kotlin metadata 2.3.0 incompatibility seen with Ads SDK 25.5.0 under the project's Kotlin 2.0.21 compiler.
