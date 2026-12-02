# Light Legimus

A small Light Phone III app for a DAISY Online bookshelf. The home screen lists issued books. The settings icon is in the top right and contains text size and login. There is no search.

## Current scope

The app connects to a DAISY Online Delivery Protocol v1 SOAP endpoint, logs in, initializes a session, and requests the `issued` content list. Enter the service's HTTPS endpoint, username and password under **Inställningar → Logga in**. The password stays in memory only for the login request and is cleared after success. Text size is saved locally.

A verified Legimus DAISY Online endpoint is not yet available in this repository. The app therefore asks for the endpoint rather than guessing it. Bookshelf items show title and author where provided. The book detail screen currently shows metadata only; DAISY download and playback are not yet implemented.

## Build

Open in Android Studio with JDK 17 and Android SDK Platform 36, then run:

```sh
./gradlew -DlightSdk.toolOnly=true :tool:assembleDebug
```

The debug APK is written to `tool/build/outputs/apk/debug/tool-debug.apk`. The Light SDK is included in this repository. The development signing key is for local sideloading.

This is an independent app, not an official Legimus client.
