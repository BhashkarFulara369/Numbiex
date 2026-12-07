# Numbiex contest demo script

## Main story — about 90 seconds

> Hi, I’m Bhaskar. I started building sensor-based projects for practical problems in agriculture and automated hydroponics. Those projects taught me that collecting a number is only the beginning: people also need to know when a sensor freezes, a packet goes missing, or an alert rule reacts too quickly. I built Numbiex to make those failures visible and understandable.

Open **Home → Open sample alert**.

> You can try Numbiex without an Arduino, an account, or a network connection. This sample contains a one-reading spike, a sustained temperature rise, and a gap in the incoming sequence. When I select this alert, the chart and reading details jump to the same event: 33 degrees at device sequence 15.

Open **Compare**.

> Both rules inspect the same recorded readings. The permissive rule catches a short spike; the sustained rule filters that out. When the signal really rises, both rules fire, but at different points. I can see exactly which samples caused each decision.

Open **Devices**, start the simulator, then inject a spike or freeze the probe.

> These controls create actual sample events in the Workbench, so I can record and replay them. Missing packets stay visible as gaps instead of being drawn as normal readings.

Open **Arcade → Greenhouse Shift → Practice**. Play a round, show the frozen probe and backup reading, then open the round in Workbench.

> Arcade turns a sensor problem into a short scenario that anyone can understand. Then I can take that round’s telemetry into Workbench and inspect the same signals, timeline, and alert rules. The game and the engineering tools share one investigation path.

Close:

> The detector, recording format, replay, comparisons, and game rules are shared Kotlin. Android and desktop share the Compose interface, while each platform connects to its own sensors, files, and serial ports. The web share viewer uses the Kotlin codec too. Numbiex helps people see not just what a device reported, but whether that report deserves their trust.

## Optional Arduino branch — about 25 seconds

Use this after **Devices** only when the board is connected and producing valid readings.

> I’ll connect the Arduino now. I select its COM port, set the baud rate to 115200, and start capture. Numbiex reads the serial frames, checks their integrity, and records the channel values with their sequence and time. If the sensor sends an `ERR` reading, Numbiex preserves it as a failed reading—it never turns a failed measurement into a real zero. I can stop the recording, export it, and open that same session on another device.

If capture is unavailable during the judging session, skip this branch and use the built-in sample and simulator. Do not claim live hardware was tested unless you have verified it immediately before the demo.

## Quick preparation

- Start with the generated sample so the main story works offline.
- Keep the COM port free: close Arduino Serial Monitor before connecting from Numbiex.
- Test the sensor, COM port, and 115200 baud before recording or presenting.
- Keep the sample ready as a fallback; avoid showing private recordings, tokens, or notifications.
- Verify the Arcade debrief-to-Workbench action before presenting that transition.
