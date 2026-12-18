#![allow(dead_code)]

use std::fs;
use std::path::Path;
use std::sync::Mutex;

use crate::ffi::{log_info, log_warn, GEQ_Q12_MAX, GEQ_Q12_MIN, GEQ_Q12_UNITY};

pub const BLOCK_SIZE: usize = 0x1cfc; // 7420 bytes
pub const CTRL_COEFFS_OFFSET: usize = 0x14; // 7400 bytes payload starting at +0x14

// Offsets inside a 7420-byte block (verified against libdtsaudio.so DtsCache)
const OFF_DIALOG_ENABLE: usize = 0x1c;
const OFF_DIALOG_SLIDER: usize = 0x20;
const OFF_STEREO_MODE: usize = 0x54;
const OFF_BASS_ENABLE: usize = 0xbc;
const OFF_BASS_LEVEL: usize = 0xc4;
const OFF_GEQ_TYPE: usize = 0xdc; // 1 = 5-band, 0 = 10-band
const OFF_GEQ_ENABLE: usize = 0xe0; // 1 = enabled, 0 = disabled
const OFF_GEQ_HEADROOM: usize = 0xe4; // u16 (0x7fff)
const OFF_GEQ_5BAND_GAINS: usize = 0xe6; // 5 * u16 (10 bytes)

const TREBLE_BOOST_DB_OFFSETS: [f64; 5] = [0.0, 0.0, 0.0, 2.86, 5.0];

const DTS_ETC_DIR: &str = "/vendor/etc/dts";
const DTS_STATE_PATH: &str = "/data/vendor/audio/dts/dts_rust_state.bin";
const PERSIST_MAGIC_V1: &[u8; 4] = b"DTSR";
const PERSIST_MAGIC_V2: &[u8; 4] = b"DTS2";

#[derive(Copy, Clone, Eq, PartialEq)]
pub enum CacheBlockIdx {
    Speaker48 = 0,
    LineOut48 = 1,
    Bt44 = 2,
    Bt48 = 3,
    Usb44 = 4,
    Usb48 = 5,
}

#[derive(Clone)]
pub struct DtsSettings {
    pub hpx_enabled: bool,
    pub bypass_enabled: bool,
    pub content_mode: i32, // 3=music, 4=movie, 6=game
    pub stereo_mode: [[i32; 10]; 4],
    pub bass_enable: [[bool; 10]; 4],
    pub treble_enable: [[bool; 10]; 4],
    pub dialog_enable: [[bool; 10]; 4],
    pub geq_enabled: bool,
    pub geq_5band_gains: [u16; 5],
    pub product_type: i32,
    pub license_status: i32, // 0 = valid
    pub versions_summary: String,
    pub customer_cfg: String,
    pub dirty: bool,
}

impl Default for DtsSettings {
    fn default() -> Self {
        Self {
            hpx_enabled: false,
            bypass_enabled: true,
            content_mode: 3, // MUSIC
            stereo_mode: [[3; 10]; 4],
            bass_enable: [[false; 10]; 4],
            treble_enable: [[false; 10]; 4],
            dialog_enable: [[false; 10]; 4],
            geq_enabled: false,
            geq_5band_gains: [4096; 5], // Q12 unity = 0 dB
            product_type: 2,
            license_status: 0,
            versions_summary: String::from(
                "EagleVersion=2.x;EagleDescription=DTS Audio (Rust);EagleNewMBHLVersion=MbhlV2;EaglePlatformVersion=T1_25-E2_0",
            ),
            customer_cfg: String::new(),
            dirty: true,
        }
    }
}

pub struct DtsState {
    pub settings: DtsSettings,
    pub base_blocks: [[u8; BLOCK_SIZE]; 6],
    pub blocks: [[u8; BLOCK_SIZE]; 6],
    pub active_device_mask: u32,
    pub loaded_mode: i32,
    pub revision: u64,
    pub speaker_bass_max: f64,
    pub accessory_bass_max: f64,
    pub speaker_dialog_max: f64,
    pub accessory_dialog_max: f64,
}

impl DtsState {
    pub fn new() -> Self {
        let mut s = Self {
            settings: DtsSettings::default(),
            base_blocks: [[0u8; BLOCK_SIZE]; 6],
            blocks: [[0u8; BLOCK_SIZE]; 6],
            active_device_mask: 0x2,
            loaded_mode: -1,
            revision: 1,
            speaker_bass_max: 1.0,
            accessory_bass_max: 0.01,
            speaker_dialog_max: 1.0,
            accessory_dialog_max: 0.01,
        };
        s.load_customer_cfg();
        s.load_persisted();
        s.reload_content_mode_blocks(if s.settings.hpx_enabled {
            s.settings.content_mode
        } else {
            2
        });
        s.apply_settings_to_cache();
        s
    }

    pub fn load_customer_cfg(&mut self) {
        let path = Path::new(DTS_ETC_DIR).join("customer.cfg");
        if let Ok(text) = fs::read_to_string(path) {
            for line in text.lines() {
                let line = line.trim();
                if line.is_empty() || line.starts_with('#') {
                    continue;
                }
                if let Some((k, v)) = line.split_once('=') {
                    let key = k.trim();
                    if let Ok(val) = v.trim().parse::<f64>() {
                        match key {
                            "setting_speaker_bass_level_max" => self.speaker_bass_max = val,
                            "setting_accessory_bass_level_max" => self.accessory_bass_max = val,
                            "setting_speaker_dialog_level_max" => self.speaker_dialog_max = val,
                            "setting_accessory_dialog_level_max" => self.accessory_dialog_max = val,
                            _ => {}
                        }
                    }
                }
            }
            self.settings.customer_cfg = text;
        }
    }

    fn load_persisted(&mut self) {
        let Ok(bytes) = fs::read(DTS_STATE_PATH) else {
            return;
        };
        if bytes.len() < 16 {
            return;
        }
        let magic = &bytes[0..4];
        if magic != PERSIST_MAGIC_V1 && magic != PERSIST_MAGIC_V2 {
            return;
        }
        self.settings.hpx_enabled = bytes[4] != 0;
        self.settings.bypass_enabled = bytes[5] != 0;
        self.settings.geq_enabled = bytes[6] != 0;
        let mode = i32::from_le_bytes([bytes[8], bytes[9], bytes[10], bytes[11]]);
        self.settings.content_mode = match mode {
            3 | 4 | 6 => mode,
            5 => 6,
            _ => 3,
        };
        if bytes.len() >= 22 {
            for i in 0..5 {
                let off = 12 + i * 2;
                let g = u16::from_le_bytes([bytes[off], bytes[off + 1]]);
                self.settings.geq_5band_gains[i] =
                    g.clamp(GEQ_Q12_MIN as u16, GEQ_Q12_MAX as u16);
            }
        }
        if magic == PERSIST_MAGIC_V2 && bytes.len() >= 22 + 40 * 4 {
            let mut off = 22;
            for r in 0..4 {
                for m in 0..10 {
                    let v = i32::from(bytes[off]);
                    if (1..=3).contains(&v) {
                        self.settings.stereo_mode[r][m] = v;
                    }
                    off += 1;
                }
            }
            for r in 0..4 {
                for m in 0..10 {
                    self.settings.bass_enable[r][m] = bytes[off] != 0;
                    off += 1;
                }
            }
            for r in 0..4 {
                for m in 0..10 {
                    self.settings.treble_enable[r][m] = bytes[off] != 0;
                    off += 1;
                }
            }
            for r in 0..4 {
                for m in 0..10 {
                    self.settings.dialog_enable[r][m] = bytes[off] != 0;
                    off += 1;
                }
            }
        }
    }

    pub fn save_persisted(&self) {
        let mut buf = [0u8; 22 + 40 * 4];
        buf[0..4].copy_from_slice(PERSIST_MAGIC_V2);
        buf[4] = u8::from(self.settings.hpx_enabled);
        buf[5] = u8::from(self.settings.bypass_enabled);
        buf[6] = u8::from(self.settings.geq_enabled);
        buf[8..12].copy_from_slice(&self.settings.content_mode.to_le_bytes());
        for i in 0..5 {
            let off = 12 + i * 2;
            buf[off..off + 2].copy_from_slice(&self.settings.geq_5band_gains[i].to_le_bytes());
        }
        let mut off = 22;
        for r in 0..4 {
            for m in 0..10 {
                buf[off] = self.settings.stereo_mode[r][m].clamp(0, 255) as u8;
                off += 1;
            }
        }
        for r in 0..4 {
            for m in 0..10 {
                buf[off] = u8::from(self.settings.bass_enable[r][m]);
                off += 1;
            }
        }
        for r in 0..4 {
            for m in 0..10 {
                buf[off] = u8::from(self.settings.treble_enable[r][m]);
                off += 1;
            }
        }
        for r in 0..4 {
            for m in 0..10 {
                buf[off] = u8::from(self.settings.dialog_enable[r][m]);
                off += 1;
            }
        }
        let _ = fs::write(DTS_STATE_PATH, buf);
    }

    pub fn reload_content_mode_blocks(&mut self, mode: i32) {
        let prefix = match mode {
            2 => "off",
            4 => "movie",
            5 | 6 => "games", // Fix: map both game1(6) and legacy 5 to games_*
            _ => "music",
        };
        let spk_name = format!("{prefix}_speaker48");
        if Self::load_tuning_file(
            &spk_name,
            &mut self.base_blocks[CacheBlockIdx::Speaker48 as usize],
        ) {
            log_info(&format!("dtscache: loaded {spk_name}"));
        } else if mode == 2 {
            // Fallback to music_speaker48 if off_speaker48 missing
            let _ = Self::load_tuning_file(
                "music_speaker48",
                &mut self.base_blocks[CacheBlockIdx::Speaker48 as usize],
            );
        }

        if mode != 2 {
            let acc44 = format!("{prefix}_accessory44");
            let acc48 = format!("{prefix}_accessory48");
            let mut tmp44 = [0u8; BLOCK_SIZE];
            let mut tmp48 = [0u8; BLOCK_SIZE];
            if Self::load_tuning_file(&acc44, &mut tmp44) {
                self.base_blocks[CacheBlockIdx::Bt44 as usize] = tmp44;
                self.base_blocks[CacheBlockIdx::Usb44 as usize] = tmp44;
            }
            if Self::load_tuning_file(&acc48, &mut tmp48) {
                self.base_blocks[CacheBlockIdx::LineOut48 as usize] = tmp48;
                self.base_blocks[CacheBlockIdx::Bt48 as usize] = tmp48;
                self.base_blocks[CacheBlockIdx::Usb48 as usize] = tmp48;
            }
        }
        self.blocks = self.base_blocks;
        self.loaded_mode = mode;
        self.settings.dirty = true;
        self.revision = self.revision.wrapping_add(1);
    }

    fn load_tuning_file(name: &str, dst: &mut [u8; BLOCK_SIZE]) -> bool {
        let path = Path::new(DTS_ETC_DIR).join(name);
        match fs::read(&path) {
            Ok(data) if data.len() >= BLOCK_SIZE => {
                dst.copy_from_slice(&data[..BLOCK_SIZE]);
                true
            }
            Ok(data) => {
                log_warn(&format!(
                    "dtscache: {} too short ({} bytes)",
                    path.display(),
                    data.len()
                ));
                false
            }
            Err(e) => {
                log_warn(&format!("dtscache: failed to read {}: {e}", path.display()));
                false
            }
        }
    }

    pub fn apply_settings_to_cache(&mut self) {
        let mode_idx = (self.settings.content_mode.clamp(0, 9)) as usize;
        for b in 0..6 {
            self.blocks[b] = self.base_blocks[b];
            let route_idx = match b {
                0 => 0,     // SPEAKER
                1 => 1,     // LINE_OUT
                2 | 3 => 2, // BLUETOOTH
                _ => 3,     // USB
            };
            let stereo = self.settings.stereo_mode[route_idx][mode_idx];
            Self::write_i32(&mut self.blocks[b], OFF_STEREO_MODE, stereo);

            if self.settings.bass_enable[route_idx][mode_idx] {
                let max_level = if route_idx == 0 {
                    self.speaker_bass_max
                } else {
                    self.accessory_bass_max
                }
                .clamp(0.0, 1.0);
                let q30 = (max_level * 1_073_741_823.0).round() as i32;
                Self::write_i32(&mut self.blocks[b], OFF_BASS_ENABLE, 1);
                Self::write_i32(&mut self.blocks[b], OFF_BASS_LEVEL, q30);
            }

            if self.settings.dialog_enable[route_idx][mode_idx] {
                let max_level = if route_idx == 0 {
                    self.speaker_dialog_max
                } else {
                    self.accessory_dialog_max
                }
                .clamp(0.0, 1.0);
                let q15 = (max_level * 32767.0).round() as i16;
                Self::write_i32(&mut self.blocks[b], OFF_DIALOG_ENABLE, 1);
                Self::write_i16(&mut self.blocks[b], OFF_DIALOG_SLIDER, q15);
            }

            let treble_on = self.settings.treble_enable[route_idx][mode_idx];
            let mut gains = if self.settings.geq_enabled {
                self.settings.geq_5band_gains
            } else {
                [GEQ_Q12_UNITY; 5]
            };
            if treble_on {
                for band in 0..5 {
                    let base_q12 = f64::from(gains[band].max(1));
                    let db = 20.0 * (base_q12 / 4096.0).log10() + TREBLE_BOOST_DB_OFFSETS[band];
                    let boosted = (10f64.powf(db / 20.0) * 4096.0)
                        .round()
                        .clamp(f64::from(GEQ_Q12_MIN), f64::from(GEQ_Q12_MAX));
                    gains[band] = boosted as u16;
                }
            }

            Self::write_i32(&mut self.blocks[b], OFF_GEQ_TYPE, 1);
            Self::write_i32(
                &mut self.blocks[b],
                OFF_GEQ_ENABLE,
                i32::from(self.settings.geq_enabled || treble_on),
            );
            if Self::read_u16(&self.blocks[b], OFF_GEQ_HEADROOM) == 0 {
                Self::write_u16(&mut self.blocks[b], OFF_GEQ_HEADROOM, 0x7fff);
            }
            for band in 0..5 {
                Self::write_u16(&mut self.blocks[b], OFF_GEQ_5BAND_GAINS + band * 2, gains[band]);
            }
        }
        self.settings.dirty = true;
        self.revision = self.revision.wrapping_add(1);
    }

    pub fn block_for_device(&self, device_mask: u32, sample_rate: u32) -> usize {
        if (device_mask & 0x0040_0002) != 0 || (device_mask & 0x0000_8000) != 0 {
            CacheBlockIdx::Speaker48 as usize
        } else if (device_mask & 0x0022_000c) != 0 {
            CacheBlockIdx::LineOut48 as usize
        } else if (device_mask & 0x0000_03f0) != 0 {
            if sample_rate < 48000 {
                CacheBlockIdx::Bt44 as usize
            } else {
                CacheBlockIdx::Bt48 as usize
            }
        } else if (device_mask & 0x0400_6000) != 0 {
            if sample_rate < 48000 {
                CacheBlockIdx::Usb44 as usize
            } else {
                CacheBlockIdx::Usb48 as usize
            }
        } else {
            CacheBlockIdx::Speaker48 as usize
        }
    }

    fn read_i32(buf: &[u8; BLOCK_SIZE], off: usize) -> i32 {
        i32::from_le_bytes([buf[off], buf[off + 1], buf[off + 2], buf[off + 3]])
    }

    fn write_i32(buf: &mut [u8; BLOCK_SIZE], off: usize, v: i32) {
        buf[off..off + 4].copy_from_slice(&v.to_le_bytes());
    }

    fn read_i16(buf: &[u8; BLOCK_SIZE], off: usize) -> i16 {
        i16::from_le_bytes([buf[off], buf[off + 1]])
    }

    fn write_i16(buf: &mut [u8; BLOCK_SIZE], off: usize, v: i16) {
        buf[off..off + 2].copy_from_slice(&v.to_le_bytes());
    }

    fn read_u16(buf: &[u8; BLOCK_SIZE], off: usize) -> u16 {
        u16::from_le_bytes([buf[off], buf[off + 1]])
    }

    fn write_u16(buf: &mut [u8; BLOCK_SIZE], off: usize, v: u16) {
        buf[off..off + 2].copy_from_slice(&v.to_le_bytes());
    }
}

static GLOBAL_STATE: Mutex<Option<DtsState>> = Mutex::new(None);

pub fn with_global_state<R>(f: impl FnOnce(&mut DtsState) -> R) -> R {
    let mut guard = GLOBAL_STATE.lock().unwrap_or_else(|e| e.into_inner());
    let state = guard.get_or_insert_with(DtsState::new);
    f(state)
}
