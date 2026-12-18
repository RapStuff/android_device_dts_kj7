# DTS Sound (`com.rapli.dtssound`)

DTS Sound is an AOSP and LineageOS audio effect controller and vendor wrapper package for **TECNO Spark 20 Pro+ (`kj7`)** and compatible Transsion devices using DTS Eagle V2. It pairs a privileged Jetpack Compose app (`DtsSound`), a Rust rewrite of `libdtsaudio.so` (`dtsaudio-rs`), and the prebuilt DTS Eagle V2 runtime libraries (`libdts-eagle-shared.so`, `libdtsdsec.so`).

## Repository Layout

```text
packages/apps/DtsSound/
├── Android.bp                              # DtsSound privileged app + sysconfig XML
├── AndroidManifest.xml
├── config.mk                               # Adds DtsSound, libdtsaudio, libdts-eagle-shared, libdtsdsec
├── dtsaudio-rs/                            # Rust AudioEffect wrapper (soundfx/libdtsaudio.so)
├── prebuilt/                               # Patched libdts-eagle-shared.so and libdtsdsec.so (32/64-bit)
├── preinstalled-packages-platform-dtssound.xml
├── res/
└── src/
```

## Components

### 1. Controller App (`DtsSound`)

`DtsSound` attaches to the global output mix (`sessionId = 0`) using standard Android `AudioEffect` APIs (`UUID 146edfc0-7ed2-11e4-80eb-0002a5d5c51b`) without Transsion framework hooks or `android.uid.system`.

- **Effect lifecycle:** Toggling DTS off calls `SET_ENABLED(0)` and `DTS_EAGLE_BYPASS(1)`, disables the effect handle, and releases it from `AudioFlinger`.
- **Audio controls:** Automatic route tracking (`Phone Speaker`, `Wired Audio`, `Bluetooth Audio`, `USB Audio`) gated by `/vendor/etc/dts/customer.cfg`, content modes (`Music`, `Movie`, `Game`), stereo widening (`Front`, `Wide`, `Natural`), and enhancements (`Bass Boost`, `Treble Boost`, `Dialog Clarity`).
- **5-band equalizer:** Interactive Bezier curve for `60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, and `14 kHz` (`-12 dB` to `+12 dB` in Q12 linear gains) with quick presets (`Flat`, `Vocal`, `Bass`, `Clear`) and per-band notes.
- **Presets and UI:** JSON preset save, apply, multi-delete, import, export, and optional startup auto-apply. Includes a Material 3 4-tab layout with custom banner support, Dynamic Color, Light/Dark/AMOLED themes, and UI scaling.
- **System integration:** Quick Settings tile (`DtsTileService`), Settings Sound entry (`IA_SETTINGS` + `SummaryProvider`), and boot restoration (`BootCompletedReceiver`).

### 2. Rust AudioEffect Wrapper (`dtsaudio-rs`)

`dtsaudio-rs` builds `libdtsaudio.so` (`vendor/lib/soundfx/libdtsaudio.so` and `vendor/lib64/soundfx/libdtsaudio.so`) via `rust_ffi_shared`. It implements the Android `audio_effect_library_t` and `effect_interface_s` ABI, manages the 7420-byte `DtsCache` parameter store, and delegates DSP calls to `libdts-eagle-shared.so`.

### 3. Prebuilt Libraries (`prebuilt/`)

`prebuilt/` ships 32-bit and 64-bit `libdts-eagle-shared.so` and `libdtsdsec.so`. `libdts-eagle-shared.so` is patched to read `ro.vendor.dts.model` instead of `ro.product.model` so license verification against `/vendor/etc/dts/dts-eagle.lic` succeeds without changing `PRODUCT_MODEL`.

## Device Tree Integration

1. Add this repository to your local manifest at `packages/apps/DtsSound`:

```xml
<project path="packages/apps/DtsSound" name="RapStuff/android_device_dts_kj7" remote="github" revision="main" />
```

2. Inherit `config.mk` in your product makefile (for example `device_kj7.mk` or `lineage_kj7.mk`):

```makefile
$(call inherit-product, packages/apps/DtsSound/config.mk)
```

3. Set `ro.vendor.dts.model` in `vendor.prop` (via `TARGET_VENDOR_PROP`) to match an authorized `android.ro.product.model://<sha1>` entry in your device's `/vendor/etc/dts/dts-eagle.lic` (for example on `kj7`):

```properties
ro.vendor.dts.model=TECNO KJ7
```

Do not set `ro.vendor.dts.model` via `PRODUCT_VENDOR_PROPERTIES`, because Make/Soong splits whitespace-separated tokens in `PRODUCT_VENDOR_PROPERTIES` and truncates model names containing spaces.

4. Register the effect in `audio_effects.xml`:

```xml
<libraries>
    <library name="dtsaudio" path="libdtsaudio.so"/>
</libraries>
<effects>
    <effect name="dtsaudio" library="dtsaudio" uuid="146edfc0-7ed2-11e4-80eb-0002a5d5c51b"/>
</effects>
```

## Vendor & SELinux Requirements

- **Vendor files:** `/vendor/etc/dts/` (`dts-eagle.lic`, `customer.cfg`, `dts_audio_settings`, and route tuning tables) and `/vendor/etc/init/dts.rc` (creates `/data/vendor/audio/dts` with `0771 audioserver audio` and sets `audioserver:audio` ownership on `dts_audio_settings`). Do not duplicate `libdtsaudio`, `libdts-eagle-shared`, or `libdtsdsec` in `vendor/`.
- **SELinux (`vendor`):** Label `/data/vendor/audio/dts(/.*)?` as `vendor_dts_data_file`, label `ro.vendor.dts.model`, `ro.vendor.dts.`, and `vendor.dts.audio.` as `vendor_dts_prop`, allow `vendor_init` to set `vendor_dts_prop` and manage `vendor_dts_data_file`, and allow `hal_audio_default` to read `vendor_dts_prop` and read/write `vendor_dts_data_file`.

## Building

```bash
source build/envsetup.sh
lunch lineage_kj7-userdebug
m DtsSound libdtsaudio
```

## License

Source code in this repository (`DtsSound`, `dtsaudio-rs`, and build files) is licensed under the [Apache License, Version 2.0](LICENSE).

Prebuilt shared libraries under `prebuilt/` (`libdts-eagle-shared.so` and `libdtsdsec.so`) remain proprietary binaries from the stock vendor firmware.
