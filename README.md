# DTS Sound (`com.rapli.dtssound`)

DTS Sound is an AOSP and LineageOS audio effect controller and vendor wrapper package for **TECNO Spark 20 Pro+ (`kj7`)** and compatible Transsion devices using DTS Eagle V2. It pairs a privileged Jetpack Compose app (`DtsSound`), a Rust implementation of `libdtsaudio.so` (`dtsaudio-rs`), and the prebuilt DTS Eagle V2 runtime libraries (`libdts-eagle-shared.so`, `libdtsdsec.so`).

## Repository Layout

```text
packages/apps/DtsSound/
├── Android.bp                                  # DtsSound privileged app + sysconfig XML
├── AndroidManifest.xml
├── LICENSE                                     # Apache License 2.0
├── README.md
├── config.mk                                   # Product packages: DtsSound, libdtsaudio, libdts-eagle-shared, libdtsdsec
├── preinstalled-packages-platform-dtssound.xml # Privileged/allowlist config for system_ext
├── dtsaudio-rs/                                # Rust AudioEffect wrapper (vendor/lib*/soundfx/libdtsaudio.so)
│   ├── Android.bp
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs                              # AUDIO_EFFECT_LIBRARY_INFO_SYM / AELI entrypoints
│       ├── ffi.rs                              # Android AudioEffect ABI & DTS Eagle/Limiter FFI bindings
│       ├── effect.rs                           # Effect lifecycle, AudioFlinger buffer routing, DTSLimiterF32 & Eagle Process
│       ├── cache.rs                            # 7420-byte DtsCache tuning blocks, customer.cfg scaling & DTS2 state persistence
│       └── params.rs                           # SET_PARAM / GET_PARAM handlers
├── prebuilt/                                   # Patched libdts-eagle-shared.so and libdtsdsec.so (32/64-bit)
├── res/
└── src/com/rapli/dtssound/
    ├── backend/                                # AudioEffect binder adapter & Eagle V2 parameter protocol
    ├── controller/                             # DtsController, DtsEffectService, DtsTileService, BootCompletedReceiver, presets
    └── ui/                                     # Material 3 Compose UI, 5-band GEQ curve, settings & theming
```

## Architecture & Signal Flow

```text
AudioFlinger (Output Mix, sessionId = 0, 48 kHz PCM_FLOAT stereo)
  │
  ▼  EFFECT_FLAG_TYPE_INSERT | EFFECT_FLAG_INSERT_LAST (0x00040010)
libdtsaudio.so (dtsaudio-rs)
  ├── DtsCache (7420-byte tuning blocks from /vendor/etc/dts/*)
  ├── DTSLimiterF32 (37,888-byte / 0x9400 aligned state)
  └── DTS_EaglePipeline_API_Process (planar f32, stride = 1, EAGLE_PCM_FORMAT_F32 = 0)
        │
        ▼
libdts-eagle-shared.so + libdtsdsec.so
```

- **In-place insert processing:** Registers as an insert-last global output mix effect (`UUID 146edfc0-7ed2-11e4-80eb-0002a5d5c51b`) supporting `PCM_16_BIT`, `PCM_32_BIT`, and `PCM_FLOAT` as well as `WRITE` (`0`) and `ACCUMULATE` (`2`) buffer access modes.
- **Fast parameter updates:** Header metadata (`EAGLE_PARAM_HEADER_0..4`) and full coefficient blocks (`0x10015217`) are cached per instance, while live GEQ (`0x10015067`), Dialog (`0x10015203`), and Bass (`0x10016303`) adjustments use Eagle fast-update parameter IDs to avoid audio dropouts.
- **Persistence:** Runtime state is stored in `/data/vendor/audio/dts/dts_rust_state.bin` (`DTS2` format) and restored across `audioserver` restarts and device reboots.

## Components

### 1. Controller App (`DtsSound`)

`DtsSound` is a `system_ext` privileged, `persistent`, `directBootAware` app that controls DTS Eagle V2 through standard Android `AudioEffect` APIs without Transsion framework hooks or `android.uid.system`.

- **Effect lifecycle:** Toggling DTS off calls `SET_ENABLED(0)` and `DTS_EAGLE_BYPASS(1)`, disables the effect handle, and releases it from `AudioFlinger` so `DTSLimiterF32` and the Eagle pipeline are completely bypassed.
- **Audio controls:** Automatic output route tracking (`Phone Speaker`, `Wired Audio`, `Bluetooth Audio`, `USB Audio`) gated by `/vendor/etc/dts/customer.cfg`, content modes (`Music`, `Movie`, `Game`), stereo widening (`Front`, `Wide`, `Natural`), and enhancements (`Bass Boost`, `Treble Boost`, `Dialog Clarity`).
- **5-band equalizer:** Interactive Bezier curve for `60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, and `14 kHz` (`-12 dB` to `+12 dB` in Q12 linear gains `0x02d5..0x5a14`, unity `4096`) with quick presets (`Flat`, `Vocal`, `Bass`, `Clear`) and per-band notes.
- **Presets and UI:** JSON preset save, apply, multi-delete, import, export, and optional startup auto-apply. Includes a Material 3 layout with custom banner support, Dynamic Color, Light/Dark/AMOLED themes, and UI scaling.
- **System integration:** Quick Settings tile (`DtsTileService`), Settings Sound entry (`IA_SETTINGS` + `SummaryProvider`), `DISPLAY_AUDIO_EFFECT_CONTROL_PANEL` handler, foreground service (`DtsEffectService`), and direct-boot restoration (`BootCompletedReceiver`).

### 2. Rust AudioEffect Wrapper (`dtsaudio-rs`)

`dtsaudio-rs` builds `libdtsaudio.so` (`vendor/lib/soundfx/libdtsaudio.so` and `vendor/lib64/soundfx/libdtsaudio.so`) via `rust_ffi_shared`.

- Implements `AUDIO_EFFECT_LIBRARY_INFO_SYM` (`AELI`) and `effect_interface_s` (`process`, `command`, `get_descriptor`).
- Installs `/vendor/etc/dts/dts-eagle.lic` via `DTS_Eagle_API_InstallLicense` and exposes license status, versions, and `customer.cfg` to the app.
- Loads mode/route tuning blocks (`music_*`, `movie_*`, `games_*`, `off_speaker48`) and scales Bass/Dialog Q30/Q15 levels using `setting_*_max` values parsed from `customer.cfg`.

### 3. Prebuilt Libraries (`prebuilt/`)

`prebuilt/` ships 32-bit and 64-bit `libdts-eagle-shared.so` and `libdtsdsec.so`. `libdts-eagle-shared.so` is patched to read `ro.vendor.dts.model` instead of `ro.product.model` so license verification against `/vendor/etc/dts/dts-eagle.lic` succeeds without altering `PRODUCT_MODEL`.

## Device Tree Integration

1. Add this repository to your local manifest at `packages/apps/DtsSound`:

```xml
<project path="packages/apps/DtsSound" name="RapStuff/android_device_dts_kj7" remote="github" revision="main" />
```

2. Inherit `config.mk` in your device or product makefile (for example `device.mk` or `lineage_kj7.mk`):

```makefile
$(call inherit-product, packages/apps/DtsSound/config.mk)
```

3. Set `ro.vendor.dts.model` in `vendor.prop` (via `TARGET_VENDOR_PROP`) to match an authorized `android.ro.product.model://<sha1>` entry in `/vendor/etc/dts/dts-eagle.lic` (for example on `kj7`):

```properties
ro.vendor.dts.model=TECNO KJ7
```

> **Note:** Do not set `ro.vendor.dts.model` via `PRODUCT_VENDOR_PROPERTIES`, because Make/Soong splits whitespace-separated tokens in `PRODUCT_VENDOR_PROPERTIES` and truncates model names containing spaces.

4. Register the library and effect in `audio_effects.xml`:

```xml
<libraries>
    <library name="dtsaudio" path="libdtsaudio.so"/>
</libraries>
<effects>
    <effect name="dtsaudio" library="dtsaudio" uuid="146edfc0-7ed2-11e4-80eb-0002a5d5c51b"/>
</effects>
```

## Vendor & SELinux Requirements

- **Vendor files:** `/vendor/etc/dts/` (`dts-eagle.lic`, `customer.cfg`, `dts_audio_settings`, and tuning tables `*_speaker48`, `*_accessory44`, `*_accessory48`, `off_speaker48`) and `/vendor/etc/init/dts.rc` (creates `/data/vendor/audio/dts` with `0771 audioserver audio` and sets `audioserver:audio` ownership on `dts_audio_settings`). Do not duplicate `libdtsaudio`, `libdts-eagle-shared`, or `libdtsdsec` in `vendor/`.
- **SELinux (`vendor`):** Label `/data/vendor/audio/dts(/.*)?` as `vendor_dts_data_file`, label `ro.vendor.dts.model`, `ro.vendor.dts.`, and `vendor.dts.audio.` as `vendor_dts_prop`, allow `vendor_init` to set `vendor_dts_prop` and manage `vendor_dts_data_file`, and allow `hal_audio_default` to read `vendor_dts_prop` and read/write `vendor_dts_data_file`.

## Building & Verification

Build the app and native effect library in AOSP/LineageOS:

```bash
source build/envsetup.sh
lunch lineage_kj7-userdebug
m DtsSound libdtsaudio
```

Quick syntax/type check for the Rust crate locally:

```bash
cargo check --manifest-path packages/apps/DtsSound/dtsaudio-rs/Cargo.toml
```

Verify runtime attachment, license property, and logs on a connected device:

```bash
adb shell getprop ro.vendor.dts.model
adb shell dumpsys media.audio_flinger | grep -A 25 "DTS Audio"
adb logcat -d -s dtsaudio-rs:*
```

## License

Source code in this repository (`DtsSound`, `dtsaudio-rs`, and build files) is licensed under the [Apache License, Version 2.0](LICENSE).

Prebuilt shared libraries under `prebuilt/` (`libdts-eagle-shared.so` and `libdtsdsec.so`) remain proprietary binaries from the stock vendor firmware.
