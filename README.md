# Legimus for Light Phone III

A small DAISY Online app for the Light Phone III. Sign in to Legimus, browse your bookshelf, search and add books in Settings, and stream DAISY audio. The player has a progress indicator, 15-second seeking, and navigation by DAISY heading level.

The app connects to MTM's DAISY Online endpoint at `https://dod.mtm.se/dodServices/`. It keeps the SOAP session cookies for requests during a session. Login details are encrypted with an Android Keystore key before storage, so the app can sign in automatically next time. Signing out clears the stored details.

The app follows the same Light SDK UI patterns as Podcast + and Sveriges Radio Light, including the Swedish keyboard. It uses the SDK's public development signing key, the same as the other test apps; this is not a production certificate.

## Build

Run `./gradlew -DlightSdk.toolOnly=true :tool:assembleDebug` in an Android/Gradle environment. The GitHub Actions **Build Legimus** workflow also produces a debug APK artifact.

## Protocol

The DAISY Online Delivery Protocol v1 [specification](https://daisy.org/activities/standards/dodp/specification-for-the-daisy-online-delivery-protocol-v1/) defines the login, issued list, dynamic menu, issue and return operations. Legimus's free-text search uses MTM's `searchFreetext` dynamic-menu question. Chapter headings are read from DAISY `ncc.html` and resolved through SMIL files to audio positions. When navigation metadata cannot be fetched, the player remains usable with one step per audio file.
