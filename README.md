# DTS Sound (`com.rapli.dtssound`)

Standalone Material 3 Expressive audio processing controller for AOSP / LineageOS builds targeting devices with stock **DTS Eagle V2** (`libdtsaudio.so`) vendor blobs, built for **TECNO Spark 20 Pro+ (`kj7`)**.

## Overview

`DtsSound` bridges directly to the vendor `AudioEffect` implementation (`146edfc0-7ed2-11e4-80eb-0002a5d5c51b`) using standard Android `AudioEffect` APIs without requiring stock Transsion framework modifications or `android.uid.system`.

### Features

- **Direct DTS Eagle V2 Control**
  - Clean attach/detach lifecycle on output mix (`sessionId = 0`) — turning DTS off sets `SET_ENABLED(0)`, `DTS_EAGLE_BYPASS(1)`, disables the framework handle, and releases the instance cleanly from `AudioFlinger`.
  - Automatic route detection (`Phone Speaker`, `Wired Audio`, `Bluetooth Audio`, `USB Audio`) gated by `/vendor/etc/dts/customer.cfg`.
  - Sound Profile (`Music`, `Movie`, `Game`), Stereo Widening (`Front`, `Wide`, `Natural`), and Enhancements (`Bass Boost`, `Treble Boost`, `Dialog Clarity`).
- **Dedicated 5-Band Equalizer Tab**
  - Live Bezier frequency response curve (`60 Hz`, `230 Hz`, `910 Hz`, `3.6 kHz`, `14 kHz`) mapped `-12 dB` to `+12 dB` via Q12 linear gains.
  - Quick presets (`Flat`, `Vocal`, `Bass`, `Clear`), per-band acoustic explanations, and tuning guide.
- **Presets & Theme Studio**
  - Save, apply, multi-delete, import, and export DTS configuration presets as JSON, plus optional auto-apply on startup.
  - Material 3 Expressive 4-tab UI with floating swipeable pill navigation bar, Split/Classic header layouts, custom image/GIF banner support, Dynamic Color + 15 seed palettes, System/Light/Dark/AMOLED modes, and UI scale control.
- **System Integration**
  - Quick Settings tile (`DtsTileService`), Settings Sound category injection (`IA_SETTINGS` + `SummaryProvider`), and boot-time state restoration (`BootCompletedReceiver`).

## Device Tree Integration

1. Clone this repository into `packages/apps/DtsSound`:

```xml
<project path="packages/apps/DtsSound" name="RapStuff/android_device_dts_kj7" remote="github" revision="main" />
```

2. Inherit `config.mk` in your device product makefile (e.g. `shinkai_kj7.mk` or `lineage_kj7.mk`):

```makefile
$(call inherit-product, packages/apps/DtsSound/config.mk)
```

## Vendor & SELinux Requirements

- **Vendor Blobs & License:**
  - `libdtsaudio.so` (`146edfc0-7ed2-11e4-80eb-0002a5d5c51b`), `libdts-eagle-shared.so`, `libdtsdsec.so`, and `/vendor/etc/dts/` (`dts-eagle.lic`, `customer.cfg`, tuning tables).
  - `PRODUCT_MODEL` must match an authorized `android.ro.product.model://<sha1>` entry in `dts-eagle.lic` (e.g., `PRODUCT_MODEL := TECNO KJ7`).
- **Init (`dts.rc`):**
  - Ensure `/data/vendor/audio/dts` is created with `0771 audioserver audio` and `dts_audio_settings` is owned by `audioserver:audio`.
- **SELinux:**
  - Label `/data/vendor/audio/dts(/.*)?` as `vendor_dts_data_file` and `ro.vendor.dts.` as `vendor_dts_prop`, and allow `hal_audio_default` read/write/create access.

## Building

```bash
source build/envsetup.sh
lunch <product>-<variant>
m DtsSound
```

## License

Licensed under the [Apache License, Version 2.0](https://www.apache.org/licenses/LICENSE-2.0).
