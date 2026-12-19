# Shahsara Retro Club

Android game client and multiplayer service for Shahsara. The Kotlin and Jetpack Compose client includes console rooms, Hokm, Shelem and backgammon. The Node.js service handles the lobby, room membership, chat, input relay and a separate WebSocket channel for voice.

## Android

Open the repository root in Android Studio with JDK 21 and the Android SDK required by `app/build.gradle.kts`. Set `ANDROID_HOME` or configure the SDK location in your local `local.properties`.

```sh
./gradlew assembleDebug testDebugUnitTest
```

The debug build uses Android's standard debug key on a fresh checkout. For a signed build, place a private `signing.properties` in the project root with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Run `./gradlew assembleRelease`. Keep the keystore and local properties out of version control.

The ARM64 native libraries are in `app/src/lockstep/jniLibs`. The JNI frontend source is in `app/src/main/cpp`. To rebuild that frontend, set `ANDROID_NDK_HOME` and run `sh tools/sega/build_native_frontend.sh`. Optional Firebase messaging uses a local `app/google-services.json`.

## Multiplayer service

Use Node.js with npm and a running MongoDB instance. From the repository root, run the following once for a new checkout.

```sh
cd server
cp .env.example .env
npm install
```

Set a unique random `JWT_SECRET` in `server/.env` and configure the database URL. Supply mail, Google OAuth and Firebase settings for the integrations you use. Start the server with `npm start` from the server directory. The default local health endpoint is `http://127.0.0.1:5010/sega-api/health`. The app uses the configured Shahsara domain, so running a local server alone does not redirect an installed app.

Game ROMs, imported cover libraries, APKs, production configuration and machine-specific deployment launchers are excluded. The server reads locally supplied cartridges from `server/roms/` and the imported catalog from `server/roms/library/`.

## Tests

Run the service and netplay tests from the repository root.

```sh
node --test server/test/*.test.cjs tools/sega/netplay.test.cjs
```

For Android UI tests use an isolated emulator with the on-screen keyboard enabled and run `./gradlew connectedDebugAndroidTest`.
