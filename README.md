<div align="center">
  <img src="assets/numbiex_logo.png" width="144" alt="Numbiex logo">
  <h1>Numbiex</h1>
  <p><strong>A signal workbench for readings that don’t look right.</strong></p>
  <p>
    <a href="https://github.com/BhashkarFulara369/Numbiex/actions/workflows/ci.yml"><img src="https://github.com/BhashkarFulara369/Numbiex/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI status"></a>
    <a href="https://github.com/BhashkarFulara369/Numbiex/releases"><img src="https://img.shields.io/github/v/release/BhashkarFulara369/Numbiex?include_prereleases&amp;label=Preview&amp;color=32b7aa" alt="Latest preview release"></a>
    <a href="sharedLogic"><img src="https://img.shields.io/badge/Kotlin-Multiplatform-7f52ff?logo=kotlin&amp;logoColor=white" alt="Kotlin Multiplatform"></a>
    <a href="sharedUI"><img src="https://img.shields.io/badge/Compose-Multiplatform-4285f4?logo=jetpackcompose&amp;logoColor=white" alt="Compose Multiplatform"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-64748b" alt="MIT license"></a>
  </p>
  <p><a href="#demo"><strong>Watch the 1-minute demo</strong></a> · <a href="https://github.com/BhashkarFulara369/Numbiex/releases"><strong>Download the preview</strong></a> · <a href="docs/SETUP.md"><strong>Build from source</strong></a></p>
</div>

> My room felt cool. My Arduino said 40 °C. Would my app catch it?

Numbiex lets you replay that reading, inspect what happened around it, and see which alert rule would fire. Capture an Arduino signal on Windows, use built-in sensors on Android, or start with a sample.

## Demo

[Watch on YouTube](https://www.youtube.com/watch?v=-VVnKU3mYKg) · [Open the GitHub issue MP4](https://github.com/user-attachments/assets/16b9f8dd-80df-491c-83c1-23422fc703d3)

https://github.com/user-attachments/assets/16b9f8dd-80df-491c-83c1-23422fc703d3

## Follow the evidence

| Workbench | Pipeline Lab | Notebook | Arcade |
| :---: | :---: | :---: | :---: |
| [<img src="docs/media/selected-alert-android.png" width="185" alt="Workbench with the 33 °C alert selected at sequence 15">](docs/media/selected-alert-android.png) | [<img src="docs/media/pipeline-lab-android.png" width="185" alt="Rule comparison showing four permissive events and one sustained event">](docs/media/pipeline-lab-android.png) | [<img src="docs/media/compare-runs-android.png" width="185" alt="Notebook comparing two humidity traces from the paired sample">](docs/media/compare-runs-android.png) | [<img src="docs/media/greenhouse-android.png" width="185" alt="Greenhouse Shift in Arcade">](docs/media/greenhouse-android.png) |
| Jump to an alert’s value, timestamp, and sequence. | See which spikes and sustained changes trigger each rule. | Label two runs, add notes, and compare a shared channel. | Investigate a stuck probe or packet loss and replay the round’s telemetry. |

*Fresh Android captures using the built-in sample recordings and Arcade.*

## Try it in 60 seconds

1. Install the Android APK or Windows MSI from [GitHub Releases](https://github.com/BhashkarFulara369/Numbiex/releases).
2. Choose **Home → Open sample alert**. Select the 33 °C alert to locate the exact reading on the trace.
3. Choose **Compare rules**. Look for the brief spike, sustained rise, and sequence gap. A failed reading or a gap resets the consecutive-reading count.
4. Open **Home → Open paired sample** to compare two runs, or open **Arcade → Practice** to investigate a simulated fault.

Samples, capture, replay, notebooks, and Arcade practice run offline. An alert explains what the rule saw. Confirm a suspected hardware fault against a reference reading.

## Arcade

In **Greenhouse Shift**, the Operator manages the fan and mist while the Engineer checks which probe to trust. In **Packet Post**, the Sender sets the reporting cadence while the Receiver decides when a reading is too old to act on.

Play solo in **Practice**, or choose **Host a friend** on Windows and **Join a friend** on Android. Both devices use the same Wi-Fi. After the round, open its telemetry in Workbench to see when the probe froze or the packets stopped arriving.

[![Nearby Arcade flow showing a Windows host, an Android guest, a shared round, and a Workbench debrief](docs/media/arcade-nearby.svg)](docs/media/arcade-nearby.svg)

## Architecture

[![Numbiex architecture showing offline capture, shared Kotlin analysis, local notebooks, and optional Supabase publishing](docs/media/architecture.svg)](docs/media/architecture.svg)

Android and Windows share the Compose screens and Kotlin analysis logic. The React viewer uses a Kotlin/JS build of the same recording codec and comparison engine. Supabase handles publishing, private storage, and revocable share links. [Module boundaries and data invariants](docs/ARCHITECTURE.md)

## Developer setup

| Target | Start here |
| --- | --- |
| **Windows** | With Azul Zulu JDK 21, run `.\gradlew.bat :desktopApp:run`. |
| **Android** | With JDK 21 and SDK Platform 37, run `androidApp` in Android Studio. The app supports Android API 24 and up. |
| **Web viewer** | With JDK 21 and Node.js 22.12+, run `npm ci` then `npm run start` from the repository root. Vite serves port 8080. |
| **Arduino** | Upload the example sketch, close Serial Monitor, then select the COM port in **Devices** at **115200 baud, 8-N-1**. |

[Full build and hardware setup](docs/SETUP.md) · [Arduino DHT11 sketch](hardware/arduino-mega-dht11/NumbiexDht11.ino) · [Release packaging](docs/RELEASING.md)

### Publish a comparison

Deploy the Supabase migrations and `view-share` function. Set the viewer’s public Supabase project settings, then use **Publish experiment…** in a notebook to create a browser link. The link gives readers access to the selected runs without an account. [Supabase and viewer setup](docs/SETUP.md#deploy-your-own-backend-and-viewer)

If Vercel displays **“This share link is incomplete or the viewer is not configured”**, open the full link with `?share=…`. If the token is present, check that `VITE_NUMBIEX_SHARE_API` is set for that deployment. Set the public Supabase key alongside it, then redeploy so Vite includes the values in the build. [Vercel troubleshooting](docs/SETUP.md#vercel-troubleshooting)

[Demo walkthrough](docs/DEMO_SCRIPT.md) · [Project essay](essay.txt) · [MIT license](LICENSE)
