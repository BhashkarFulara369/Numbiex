# Arcade sound effects

These six short WAV files are converted from Kenney's Interface Sounds 1.0 pack. The original OGG filenames are mapped below; all files are mono, 16-bit PCM at 44.1 kHz so desktop and Android can play the same assets.

| Numbiex asset | Kenney source | Use |
| --- | --- | --- |
| `arcade_switch.wav` | `toggle_001.ogg` | UI/role switches |
| `arcade_fan_start.wav` | `open_001.ogg` | Greenhouse fan start |
| `arcade_mist.wav` | `drop_001.ogg` | Greenhouse mist action |
| `arcade_packet_send.wav` | `pluck_001.ogg` | Packet sent |
| `arcade_packet_receive.wav` | `confirmation_001.ogg` | Packet received |
| `arcade_round_end.wav` | `confirmation_002.ogg` | Round completion |

Kenney's CC0 license is in `../Kenney-Interface-Sounds-LICENSE.txt`.

The six runtime WAVs are in `sharedUI/src/commonMain/composeResources/files/audio/`. Update that directory when replacing a cue.
