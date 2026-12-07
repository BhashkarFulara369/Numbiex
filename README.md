<!-- Centered project mark -->
<p align="center">
  <img src="assets/numbiex_logo.png" alt="Numbiex cat-and-number logo" width="240">
</p>

<h1 align="center">Numbiex</h1>

<p align="center">
  <strong>Signal Investigation Studio</strong><br>
  Understand what a signal says—and when it might be misleading.
</p>

<p align="center">
  Kotlin Multiplatform · Compose Multiplatform · Android · Windows · Web viewer
</p>

<p align="center">
  <a href="https://github.com/BhashkarFulara369/Numbiex">Source repository</a>
</p>

## Demo video

_Add the public demo video link here after publishing._

## About

Numbiex is a cross-platform application for exploring sensor data and the decisions people make from it. **Workbench** records, replays, and compares multi-channel signals. **Arcade** turns signal problems into short, playable scenarios: spot a frozen greenhouse probe or notice stale readings during packet loss.

You can explore the app without an Arduino. Android and Windows include deterministic simulations and sample recordings; Android can also record supported device sensors. The same Kotlin domain logic drives the Android and desktop experiences.

## Features

### Workbench

- Record simulated signals on Android and Windows, and available physical sensors on Android.
- Capture Arduino serial data from Windows, or inspect and map numeric CSV streams.
- Import and export portable `.nmbx` recordings and `.nmbxp` CSV presets.
- Replay signals at adjustable speeds, inspect events, and compare threshold rules against the same readings.
- Save experiments locally and compare runs across any channel present in both sessions.

### Arcade

- Play **Greenhouse Shift**, where a frozen probe can hide rising greenhouse temperatures.
- Play **Packet Post**, where lost packets can leave a receiver relying on stale data.
- Practice offline or use nearby LAN play with a Windows host and Android client.
- Open completed game telemetry in Workbench to inspect the evidence behind a round.

### Sharing

- Optionally publish read-only experiment comparisons through Supabase.
- Open published comparisons in the web viewer, which uses the Kotlin/JS codec and analysis API.
- Keep capture, replay, and local notebook features available offline.

## Technology and architecture

Numbiex uses Kotlin Multiplatform to share domain behavior and Compose Multiplatform to share the native Android and desktop interface.

| Module | Responsibility |
| --- | --- |
| `sharedLogic` | Common signal models, session formats, acquisition and analysis rules, notebook comparison, and Arcade simulation. It targets Android, JVM, and JavaScript. |
| `sharedUI` | Shared Compose UI used by the Android and desktop applications. |
| `androidApp` | Android entry point, document pickers, device sensors, preferences, and LAN client. |
| `desktopApp` | Windows/JVM entry point, serial-port adapter, file pickers, and LAN host. |
| `webApp` | React share viewer backed by the compiled Kotlin/JS `sharedLogic` module. |
| `cloud/supabase` | Optional database migrations and the share-resolution Edge Function. |
| `hardware/arduino-mega-dht11` | Example Arduino Mega and DHT11 firmware using the Numbiex serial protocol. |

This checkout uses Kotlin 2.4.20, Compose Multiplatform 1.12.1, Android Gradle Plugin 9.1.1, and Gradle 9.5.1. Versions are managed in `gradle/libs.versions.toml` and the Gradle wrapper. Android and desktop share the session format, threshold engine, generated scenarios, and Compose screens. Platform-specific code stays at the edges for Android sensors, Windows serial ports, document access, and LAN hosting.

## Requirements

- JDK 21 (the Gradle daemon toolchain is configured for Azul JDK 21).
- Android Studio with the Android SDK for Android builds and emulator/device runs.
- Node.js and npm for the web viewer.
- Windows for the desktop serial adapter and MSI packaging.

The Gradle wrapper downloads the configured Gradle distribution on its first run. No Arduino or Supabase project is needed for the sample, simulator, local replay, or Arcade practice mode.

## Run the apps

Run these commands from the repository root.

### Windows desktop

Run the app:

```powershell
.\gradlew.bat :desktopApp:run
```

Build the Windows MSI:

```powershell
.\gradlew.bat :desktopApp:packageMsi
```

### Android

Build a debug APK:

```powershell
.\gradlew.bat :androidApp:assembleDebug
```

Install on a connected Android device or running emulator:

```powershell
.\gradlew.bat :androidApp:installDebug
```

For a Pixel emulator, create and start an AVD in Android Studio first. Android direct USB serial capture is not implemented; use the built-in simulator, supported Android sensors, or import a recording.

### Web share viewer

Install the JavaScript dependencies and start the local viewer:

```powershell
npm ci
npm run start
```

Create a production build:

```powershell
npm run build
```

The build compiles the Kotlin/JS library before TypeScript checking and bundling the React viewer. To run its decoder checks:

```powershell
npm test --workspace webApp
```

## Try a sample

1. Launch Numbiex on Android or Windows.
2. Open **Home → Open sample** to load the deterministic room-sensor fixture.
3. Explore its graph, select the alert, or open **Compare** to compare the permissive and sustained rules.
4. Open **Arcade → Practice** and play Greenhouse Shift or Packet Post.
5. From a completed round, open its generated telemetry in Workbench.

The bundled fixture contains a baseline, an isolated temperature spike, a sustained rise, and a sequence gap. The default sustained rule reports a trigger at sample index 15, sequence 15, at 33 °C. Pipeline Lab also demonstrates where permissive and sustained rules differ. Detection uses recorded sample order, so changing replay speed does not change results.

For the included four-column CSV example, see [the sample preset](assets/examples/four-column-sensor.nmbxp).

## Data formats and integrity

Numbiex reads legacy `NUMBIEX1` and `NUMBIEX2` recordings and writes channel-capable `NUMBIEX3` sessions when appropriate. Sessions preserve named numeric channels, timestamps, sequence numbers, missing-data markers, and integrity history.

A verified footer/checksum is reported as verified. A clean but incomplete prefix is recovered without inventing a completion footer. Invalid structure, checksum mismatches, or trailing data are reported as corrupted. The original recording remains available for investigation.

## Connect an Arduino

The example firmware is [`NumbiexDht11.ino`](hardware/arduino-mega-dht11/NumbiexDht11.ino). It is written for an Arduino Mega and DHT11 sensor and sends CRC-protected records at **115200 baud, 8-N-1**.

1. Install the Adafruit DHT library and its Unified Sensor dependency in Arduino IDE.
2. Connect the DHT11 data line to Mega digital pin 2, plus power and ground. Follow the sensor or breakout-board documentation for pull-up requirements.
3. Select the Mega board and its COM port in Arduino IDE, then upload the sketch.
4. Close Serial Monitor so it releases the port.
5. In Numbiex on Windows, open **Devices**, refresh the available ports, select the Mega, and connect.

The desktop serial decoder supports the included `NMBX1` CRC-framed protocol and configured numeric CSV presets. Failed sensor reads remain failed readings; they are not converted to zero-valued measurements.

## Optional cloud sharing

Local capture, replay, and experiments work without a backend. Cloud publishing requires a configured Supabase project, the repository migrations, a deployed `view-share` Edge Function, and a hosted web viewer.

1. Apply the SQL migrations in `cloud/supabase/migrations/` in filename order.
2. From the repository root, link the Supabase project and set the service-role key as an Edge Function secret:

   ```powershell
   supabase link --project-ref YOUR_PROJECT_REF
   supabase secrets set SUPABASE_SERVICE_ROLE_KEY=YOUR_SERVICE_ROLE_KEY
   supabase functions deploy view-share --no-verify-jwt
   ```

3. Create `webApp/.env.local` with the viewer's public values, then run `npm run build` and host `webApp/dist`:

   ```text
   VITE_NUMBIEX_SHARE_API=https://YOUR_PROJECT_REF.supabase.co/functions/v1
   VITE_NUMBIEX_SUPABASE_ANON_KEY=YOUR_PUBLIC_ANON_OR_PUBLISHABLE_KEY
   ```

4. In Numbiex, open **Publish experiment…** and use the project URL, public anon/publishable key, and hosted viewer URL. Desktop/Android builds can receive `NUMBIEX_SUPABASE_URL`, `NUMBIEX_SUPABASE_ANON_KEY`, and `NUMBIEX_SHARE_VIEWER_URL` as environment values. The service-role key belongs only in the Supabase function environment. Never place it in the application, browser config, or Git repository.

Never put a Supabase service-role key in the app, browser environment, or Git repository. Keep local values in ignored environment files and configure service-role secrets only in the Supabase function environment. The current nearby LAN flow uses private-network HTTP and is a prototype transport; do not expose it to public networks.

## Build and checks

Compile/package the Android and Windows applications:

```powershell
.\gradlew.bat :androidApp:assembleDebug :desktopApp:compileKotlin
```

Run the shared and desktop JVM checks:

```powershell
.\gradlew.bat :sharedLogic:jvmTest :sharedUI:jvmTest :desktopApp:test
```

Run web viewer checks:

```powershell
npm test --workspace webApp
npm run build
```

## Repository layout

```text
Numbiex/
├── androidApp/       Android application and platform integrations
├── desktopApp/       Windows/JVM application and serial integration
├── sharedLogic/      Shared Kotlin domain and analysis engine
├── sharedUI/         Shared Compose Multiplatform interface
├── webApp/           React viewer backed by Kotlin/JS
├── cloud/            Optional Supabase migrations and function
├── hardware/         Arduino example firmware
├── assets/           Brand reference and portable example preset
├── essay.txt         Kotlin Multiplatform contest essay
└── gradle/           Wrapper configuration and version catalog
```

## Known platform scope

- Desktop serial capture is Windows-specific; Android uses device sensors, imports, and simulation.
- Practice mode is offline. LAN play currently supports Windows hosting with Android joining; Bluetooth is not implemented.
- Cloud sharing is opt-in and needs external Supabase deployment.
- The generated Android release APK is unsigned. Public distribution still requires release signing and store setup.
- Desktop MSI packaging builds locally, but a Microsoft Store submission still needs the chosen package route, listing, privacy/support information, and certification checks.

## License

This project is licensed under the MIT License. See [`LICENSE`](LICENSE).

## Contest essay

The personal project essay is available in [`essay.txt`](essay.txt).
