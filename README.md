# TRN Control Panel for Android

An open-source native Android controller for the **TRN Black Pearl** USB-C DAC/AMP (`VID: 0x3302`, `PID: 0x43E8`), built with **Kotlin** and **Jetpack Compose (Material 3)**.

Inspired by and protocol-compatible with [pyBlackPearl](https://github.com/cheesyserg/pyBlackPearl) by **cheesyserg / KDRN** (GPL-3.0).

---

## Screenshots

| DAC Settings | Parametric EQ | About |
| :---: | :---: | :---: |
| ![DAC Settings](docs/screenshots/dac-settings.png) | ![Parametric EQ](docs/screenshots/parametric-eq.png) | ![About](docs/screenshots/about.png) |

---

## Download

Grab the prebuilt APK (`2.0 MB`, Android 8.0+) from the **[Releases](https://github.com/keeghan/trn-black-pearl-android/releases)** page — no build tools required.

- Latest: `trn-control-panel-v1.0.apk`
- SHA-256: `AC521ABCC1E1F3B9291EBD65E5F49C9C61D7D36854C7CE602EE3CABC8F10D469`

---

## Features

### DAC Settings
- **Hardware Info**: Manufacturer, Product, Firmware version, and tap-to-reveal masked Serial number, with live refresh.
- **Microphone Settings**: Hardware Mic Gain slider (`-15 dB` to `+15 dB`).
- **Audio Settings**:
  - Hardware Volume (`0%–100%`) with dynamic EQ clipping headroom warnings.
  - Channel Balance (`L 15` .. `Center` .. `R 15`).
- **DAC Configuration**:
  - **Digital Filter**: `FAST-LL`, `Fast-PC (BEST)`, `Slow-LL`, `SLOW-PC`, `NOS` (with live descriptions).
  - **Gain Mode**: `LOW` / `HIGH`.
  - **Amp Topology**: `CLASS H` / `CLASS AB`.
- **Factory Reset**: Restores balance, digital filter, gain mode, amp topology, mic gain, and all 10 EQ bands to defaults, then commits directly to hardware flash.

### 10-Band Parametric EQ
- **Interactive EQ Graph**: Log frequency scale (`20 Hz–20 kHz`), auto-scaling dB grid (`±18 dB` min, `6 dB` steps), dashed orange **Digital Ceiling** headroom line, touch-drag control nodes, two-finger pinch to adjust active band `Q`, and toggleable curve legend.
- **Graph View & List View**: Switch seamlessly between the large interactive graph + Active Band Editor and a compact graph + scrollable 10-band editor list.
- **Per-Band Controls**: Enable/Disable, filter type (`PK`, `LS`, `HS`), Frequency (`20–20000 Hz`), Gain (`-10.0..+10.0 dB`), `Q` (`0.1–18.0`), and individual Freq/Gain/Q locks.
- **Auto-Level Headroom Protection**: Automatically attenuates hardware volume if an EQ boost would exceed digital headroom, and highlights clipping risk when volume is raised manually past the safe ceiling.
- **Presets & Matching**: Create, switch, and delete presets (protecting the built-in `None` preset). Automatically matches connected hardware EQ against saved presets on sync. Stored locally as `settings.json`.
- **File Import / Export (Storage Access Framework)**:
  - Import REW measurements and target curves (`.txt` / `.csv`), normalized at `1 kHz` and downsampled.
  - Import and export Equalizer APO / Squig.link AutoEQ presets (`.txt`, `Locale.US` formatting).

### Uninterrupted Audio & Hardware Sync
- Claims **only** the USB HID control interface (`USB_CLASS_HID`), leaving the USB Audio interface untouched so playback continues without interruption.
- Coalesced `40ms` live writes with immediate DSP latch (`CMD_TEMP_WRITE`) and debounced `3000ms` flash commits (`CMD_FLASH_EQ`).
- Polls hardware volume every `350ms` while foregrounded and idle so physical DAC volume button presses stay synced in the app.
- Uses Interrupt OUT/IN transfers with automatic HID `SET_REPORT` control-transfer fallback.

---

## Requirements

- **Android**: Android 8.0 (API 26) or higher with USB Host (OTG) support.
- **Hardware**: TRN Black Pearl USB-C DAC/AMP (`VID 0x3302`, `PID 0x43E8`).
- **Build Toolchain**: Android Studio with Android Gradle Plugin `9.5.3`, Kotlin `2.2.10`, Java `11`, `compileSdk 37`.

---

## Project Structure

```text
app/src/main/java/com/example/trnblackpearl/
├── MainActivity.kt                  # Edge-to-edge host, USB attach intents, lifecycle hooks
├── domain/
│   ├── model/DacModels.kt           # DAC enums, EqBand, EqPreset, AppSettings, ConnectionState
│   └── dsp/
│       ├── BiquadMath.kt            # RBJ biquad math, volume scaling, headroom calculation
│       ├── AutoEqParser.kt          # Equalizer APO / Squig.link import & Locale.US export
│       ├── RewCurveParser.kt        # REW .txt/.csv parser, 1 kHz normalization, downsampling
│       └── PresetMatcher.kt         # Matches connected hardware EQ against saved presets
├── data/
│   ├── protocol/BlackPearlProtocol.kt       # 64-byte 0x4B HID packet encoder/decoder
│   ├── usb/
│   │   ├── BlackPearlTransport.kt           # Transport abstraction
│   │   └── AndroidUsbBlackPearlTransport.kt # Android UsbManager HID driver
│   └── repository/
│       ├── SettingsRepository.kt            # Atomic settings.json persistence
│       └── BlackPearlRepository.kt          # Sync, 40ms coalescer, 3s flash, 350ms polling
└── ui/
    ├── theme/                       # Dark/light Fluent-inspired Material 3 palette
    ├── viewmodel/BlackPearlViewModel.kt     # Reactive UI state & actions
    ├── components/
    │   ├── EqGraphCanvas.kt         # Compose Canvas EQ graph (drag, pinch-Q, legend)
    │   └── CommonComponents.kt      # Status banner, dropdown card, volume card, dialogs
    ├── screens/
    │   ├── DacSettingsScreen.kt
    │   ├── ParametricEqScreen.kt
    │   └── AboutScreen.kt
    └── TrnBlackPearlApp.kt          # Adaptive NavigationBar / NavigationRail + SAF launchers
```

---

## HID Protocol Summary

All packets are fixed **64 bytes**, zero-padded, starting with report ID `0x4B`. Multi-byte integers and IEEE-754 floats are little-endian.

| Feature | Op | Cmd | Notes |
| :--- | :---: | :---: | :--- |
| Firmware Version | Read `0x80` | `0x0C` | Null-terminated ASCII from byte `4` |
| Digital Filter | `0x80`/`0x01` | `0x11` | `01` FAST-LL, `02` Fast-PC, `03` Slow-LL, `04` SLOW-PC, `05` NOS |
| Gain Mode | `0x80`/`0x01` | `0x19` | `00` LOW, `01` HIGH |
| Amp Topology | `0x80`/`0x01` | `0x1D` | `00` CLASS H, `01` CLASS AB |
| Hardware Volume | `0x80`/`0x01` | `0x03` | Signed int16 LE (`-9472..6440`, `256` units/dB) |
| Mic Gain | `0x80`/`0x01` | `0x02` | Sub-length `0x02`, signed int8 (`-15..+15 dB`) |
| Channel Balance | `0x80`/`0x01` | `0x16` | Dual-channel write (Left `0x01`, Right `0x00`) with `10ms` gap |
| Parametric EQ Band | `0x80`/`0x01` | `0x09` | 5× float32 LE biquads + freq/Q/gain/type/slot; disabled bands send `0.0 dB` |
| Live Temp Latch | Write `0x01` | `0x0A` | `[4B, 01, 0A, 04, FF, FF, FF, FF, 00]` |
| Commit to Flash | Write `0x01` | `0x01` | `[4B, 01, 01, 01, 00]` |

---

## Building & Testing

Run all JVM unit tests and build the debug APK:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
```

Test coverage (`app/src/test/java/com/example/trnblackpearl/`):
- `BiquadMathTest` — `PK`/`LS`/`HS` response accuracy, volume bounds, headroom & clipping detection.
- `BlackPearlProtocolTest` — Byte-for-byte encoding/decoding for all commands, balance math, disabled band `0.0 dB`, and `< 0.25 dB` ghost-gain snap.
- `ParsersAndMatcherTest` — AutoEQ round-trip/clamping, REW normalization/downsampling, preset matching.
- `BlackPearlRepositoryTest` — Full sync, coalesced writes + latch + flash commit, and factory reset using a test-only `FakeBlackPearlTransport`.

---

## Privacy

This app runs completely offline. It requests no internet permission, collects no analytics or telemetry, and stores presets locally on-device (`filesDir/settings.json`).

---

## Acknowledgements & License

Special thanks to **[pyBlackPearl](https://github.com/cheesyserg/pyBlackPearl)** by **cheesyserg** and **KDRN** for reverse-engineering the Walkplay HID protocol used by the TRN Black Pearl and providing the desktop Python reference implementation (licensed under **GPL-3.0**).

This Android port is provided as open-source software under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE) for details.
