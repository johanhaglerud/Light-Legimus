# Light Legimus

A small Light Phone III app for a DAISY Online bookshelf. The home screen lists issued books. The settings icon is in the top right and contains text size and login. There is no search.

## Current scope

The app connects to MTM's DAISY Online endpoint at `https://dod.mtm.se/dodServices/`, logs in, initializes a session, and requests the `issued` content list. Enter a Legimus username and password under **Inställningar → Logga in**. The endpoint can be edited if MTM changes it. The password is not saved to local storage and is cleared from the view model after success. Text size is saved locally.

The endpoint and SOAP behavior came from MTM integration information supplied for this project. The SOAP action names and session initialization sequence follow the [official DAISY Online v1 WSDL](https://www.daisy.org/projects/daisy-online-delivery/do-wsdl-10.wsdl) and [protocol specification](https://daisy.org/activities/standards/dodp/specification-for-the-daisy-online-delivery-protocol-v1/). Bookshelf items show title and author where provided. Tap a book and then **SPELA** to request its DAISY resources and play MP3 audio. The player has pause and ±15 second controls. This first player version needs testing with a real book; chapter navigation and protected formats are not yet supported.

## Build

Open in Android Studio with JDK 17 and Android SDK Platform 36, then run:

```sh
./gradlew -DlightSdk.toolOnly=true :tool:assembleDebug
```

The debug APK is written to `tool/build/outputs/apk/debug/tool-debug.apk`. The Light SDK is included in this repository. The development signing key is for local sideloading.

This is an independent app, not an official Legimus client.
