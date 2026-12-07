# Numbiex architecture

Numbiex is organized so the signal rules and portable recording format stay independent of Android, desktop, Compose, and web presentation code.

[![Numbiex system architecture](media/architecture.svg)](media/architecture.svg)

## Boundaries

- **`sharedLogic`** owns the platform-neutral domain: named `Double` channels, recording integrity and recovery, replay, threshold detection, comparison, notebook rules, CSV decoding, simulation, and Arcade state transitions. Its Android/JVM/JS source sets use platform-specific Ktor clients only at the transport edge.
- **`sharedUI`** owns the Compose experience shared by Android and desktop. `WorkbenchController` owns capture/session state; `WorkbenchViewModel` owns navigation and replay presentation state. Screens render state and call actions. UI-only state should stay local only when losing it on leaving the screen is an acceptable interaction.
- **`androidApp`** owns Activity/document integration, Android sensors, and Android preferences. **`desktopApp`** owns serial ports, native file dialogs, local LAN hosting, and Windows packaging.
- **`webApp`** is a read-only share viewer. It calls the compiled Kotlin/JS API for decoding and comparisons rather than maintaining a second session codec.
- **`cloud/supabase`** is optional. The app can capture, replay, compare, and play without network access or cloud credentials.

## Code paths in the diagrams

| Path | Start with |
| --- | --- |
| Native Arcade round | [`ArcadeEngine`](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeEngine.kt) advances the round. [`ArcadeRoleView`](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeRoleView.kt) limits the live view to what the player can see, and [`ArcadeRoundScoring`](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeRoundScoring.kt) evaluates the result. |
| Nearby room | The [room controller contract](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeRoomController.kt) is shared by the Windows host and Android client. The [command codec](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeMessageCodec.kt) and [snapshot codec](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeRoomSnapshotCodec.kt) encode the messages between them. |
| Arcade to Workbench | The [replay codec](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeReplayCodec.kt) preserves a round's commands. [`ArcadeTelemetry`](../sharedLogic/src/commonMain/kotlin/org/numbiex/project/arcade/ArcadeTelemetry.kt) turns the round into a signal session for [readings](../sharedUI/src/commonMain/kotlin/org/numbiex/project/RecordingReadings.kt), [trace plotting](../sharedUI/src/commonMain/kotlin/org/numbiex/project/RecordingPlot.kt), and [replay controls and alerts](../sharedUI/src/commonMain/kotlin/org/numbiex/project/RecordingReplay.kt). |
| Published notebook | [`WebSessionApi.js.kt`](../sharedLogic/src/jsMain/kotlin/org/numbiex/project/WebSessionApi.js.kt) exports the shared decoding and comparison functions consumed by the [React share viewer](../webApp/src/ShareViewer.tsx). |

## Core invariants

- Named channels are authoritative. The legacy temperature and humidity integer properties exist only to read and write older session formats.
- Detection runs in recorded sample order. Invalid readings, failures, and sequence gaps reset consecutive-sample counts.
- Import decodes before replacing the current workspace. Incomplete and corrupted sources retain provenance when re-exported.
- A share token is generated for the owner; only its hash is stored. The service-role key belongs in the Supabase function environment, never in a client build.
- LAN invitations are user initiated and validated as private-network addresses. The current prototype transport uses cleartext HTTP for local Wi-Fi; do not expose it to public networks.

## Change guidance

1. Put platform-independent rules in `sharedLogic/src/commonMain` and cover them in `commonTest`.
2. Keep Compose rendering and user interaction in `sharedUI`; do not add Android/JVM APIs to common source sets.
3. Put operating-system calls behind the existing host callbacks or source/storage interfaces.
4. Add tests at the lowest layer that expresses the behavior: codec/detector tests for rules, controller tests for orchestration, and Compose tests for user-visible flows.
5. Run the commands under [Build and checks](SETUP.md#build-and-checks) before preparing a tagged release.

## Deliberate scope

Android and Windows desktop are the primary interactive clients. The web target is a share viewer backed by Kotlin/JS, not a full browser version of Workbench. USB serial on Android, Bluetooth multiplayer, and generative AI are not implemented. New integrations should solve a clear user task and preserve the offline path rather than adding a generic chat surface.
