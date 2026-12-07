<p align="center"><img src="assets/numbiex_logo.png" alt="Numbiex logo" width="180"></p>

# Numbiex

*My room felt cool. My Arduino said forty. Would my app catch it?*

I built Numbiex to investigate that moment. Record a signal, replay the suspicious reading in context, and see which rule would have raised an alert. Start with a DHT11 on an Arduino, the sensors already in your Android phone, or a built-in simulation.

## One-minute demo

https://github.com/user-attachments/assets/16b9f8dd-80df-491c-83c1-23422fc703d3

[Watch the one-minute demo on YouTube](https://www.youtube.com/watch?v=-VVnKU3mYKg)

## Reproduce the mystery

1. On Android or Windows, choose **Home → Open sample alert**. The recording contains a brief spike, a sustained rise, and a sequence gap.
2. Select an alert to jump to the reading that triggered it. Inspect its value, timestamp, and sequence number alongside neighboring readings.
3. Open **Compare rules**. Compare a threshold that fires after one reading with a rule that requires consecutive readings. Failed readings and sequence gaps reset the consecutive count.
4. Choose **Home → Open paired sample** to compare two runs on a shared channel. Then try **Arcade → Practice** and open the completed round's telemetry in Workbench.

The sample, simulator, local notebook, and Arcade practice work offline with no account or hardware. Rules explain when an alert fired. Confirming whether a real sensor was wrong still takes a reference measurement or other evidence.

## Run it on your machine

Check [GitHub Releases](https://github.com/BhashkarFulara369/Numbiex/releases) for installable Android or Windows builds.

To build from source, clone the repository and run these commands from its root.

```sh
git clone https://github.com/BhashkarFulara369/Numbiex.git
cd Numbiex
```

- Install **Azul Zulu JDK 21** and point `JAVA_HOME` to it. The wrapper downloads the pinned Gradle version on first use.
- For Android builds, install **Android SDK Platform 37** in Android Studio and accept the SDK licenses. Set `ANDROID_HOME` to the SDK directory or let Android Studio generate `local.properties` with `sdk.dir`. Android devices and emulators need API 24 or later.
- Install **Node.js 22.12+** with npm for the web viewer. The first build needs internet access to fetch dependencies.

### Windows desktop

```powershell
.\gradlew.bat :desktopApp:run
```

Build an installer with `.\gradlew.bat :desktopApp:packageMsi`. See [release packaging and signing](docs/RELEASING.md) for Android APKs, Windows MSI/MSIX packages, and tagged releases.

### Android

Open the repository in Android Studio and run `androidApp` on a device or emulator, or use the wrapper from PowerShell.

```powershell
.\gradlew.bat :androidApp:assembleDebug
.\gradlew.bat :androidApp:installDebug
```

On macOS or Linux, use `./gradlew` in place of `.\gradlew.bat`. The debug APK is under `androidApp/build/outputs/apk/debug/`. A physical Android device can capture ambient light, air pressure, and acceleration magnitude when its hardware provides those sensors.

### Web share viewer

```sh
npm ci
npm run start
```

Open [http://localhost:8080](http://localhost:8080). The viewer shows its landing screen until you open a configured experiment link. The npm scripts compile shared Kotlin logic to JavaScript before starting Vite. For deployment, run `npm run build` and serve `webApp/dist` from a static HTTPS host.

## Bring your own signal

- **Arduino Mega + DHT11.** Install the Adafruit DHT sensor library and Adafruit Unified Sensor dependency in Arduino IDE. Wire the DHT11 data line to Mega pin 2, connect power and ground per your sensor module, and upload the [example sketch](hardware/arduino-mega-dht11/NumbiexDht11.ino). Close Serial Monitor. In Numbiex on Windows, open **Devices**, refresh the ports, select the Mega's COM port, and connect at **115200 baud, 8-N-1**. The sketch sends CRC-protected `NMBX1` frames every two seconds and explicitly marks failed sensor reads. If no port appears, check the USB data cable and board driver.
- **Other serial devices.** Open **Devices → Serial inspector** to preview raw lines and map unquoted numeric CSV columns to channels and units. Test the mapping before applying it live. Save the mapping as a `.nmbxp` preset or try the [four-column example](assets/examples/four-column-sensor.nmbxp).
- **Portable recordings.** Import and export `.nmbx` sessions. The codec reads legacy `NUMBIEX1` and `NUMBIEX2` files and supports named channels in `NUMBIEX3`. Workbench distinguishes verified recordings, recovered incomplete prefixes, and corrupted sessions.
- **Arcade.** In **Greenhouse Shift**, a frozen probe can hide a rising temperature. In **Packet Post**, missed messages can make a receiver act on stale data. Play offline or try nearby play with a Windows host and Android client on the same trusted Wi-Fi network.

The supported hardware paths are Windows USB serial and built-in Android sensors. HC-05 Bluetooth capture, Android USB serial, and Bluetooth multiplayer are outside the current app's scope.

## Share the evidence with Supabase

Use the notebook to compare two runs and write down what changed. When you publish, **Supabase Auth** signs in the publisher with email and password, **private Storage** holds the recording files, and **Postgres** stores experiment and share metadata with owner-scoped access. The React viewer uses the shared Kotlin/JS codec to show run details, overlay a common channel, and inspect readings, gaps, and recording integrity.

Anyone with the share link can read the published comparison without an account. The `view-share` Edge Function checks the token against its stored hash and returns recording URLs that expire after five minutes. Revoking the link blocks future lookups. Previously issued download URLs expire on their own.

### Deploy your own backend and viewer

1. Create a Supabase project and an email/password user for publishing. Install the [Supabase CLI](https://supabase.com/docs/guides/local-development/cli/getting-started).
2. Run these commands from the repository root in PowerShell. In a Unix shell, use `cp` in place of `Copy-Item`.

   ```powershell
   Copy-Item cloud/supabase/config.toml.example cloud/supabase/config.toml
   supabase login
   supabase --workdir cloud link --project-ref YOUR_PROJECT_REF
   supabase --workdir cloud db push
   supabase --workdir cloud functions deploy view-share --no-verify-jwt
   ```

   The hosted function receives its service-role key from Supabase. Use only a public publishable or anon key in the app and viewer. [Supabase Edge Function environment variables](https://supabase.com/docs/guides/functions/secrets)
3. Copy [the viewer environment example](webApp/.env.example) to `webApp/.env.local` and replace the placeholders. Restart the dev server after editing or rebuild the production output before hosting it.
4. Open the paired sample in Numbiex and choose **Publish experiment…**. Enter your project URL (`https://YOUR_PROJECT_REF.supabase.co`), public key, viewer URL, and publisher credentials. Open the resulting link in a private browser window to check reader access.
5. To prefill the native publishing settings, export the variables in [the native configuration example](cloud/.env.example) before launching desktop or building Android. The example is a reference file and is not loaded automatically.

## Code map and checks

| Path | Start here for |
| --- | --- |
| [`sharedLogic`](sharedLogic) | Recording codecs, replay, thresholds, experiment comparisons, Arcade mechanics, and Kotlin/JS |
| [`sharedUI`](sharedUI) | Compose screens for Workbench, Devices, Pipeline Lab, the notebook, and Arcade |
| [`androidApp`](androidApp), [`desktopApp`](desktopApp) | Device sensors, serial ports, file pickers, and nearby play |
| [`webApp`](webApp), [`cloud/supabase`](cloud/supabase) | React share viewer, database migrations, and the share-resolution function |

```powershell
.\gradlew.bat :sharedLogic:jvmTest :sharedUI:jvmTest :desktopApp:test :androidApp:testDebugUnitTest :androidApp:assembleDebug
npm test --workspace webApp
npm run build
```

See the [architecture notes](docs/ARCHITECTURE.md), [CI workflow](.github/workflows/ci.yml), [demo walkthrough](docs/DEMO_SCRIPT.md), [project essay](essay.txt), and [MIT license](LICENSE).
