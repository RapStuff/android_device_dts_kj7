#![allow(non_snake_case, dead_code)]

use std::ffi::{c_char, c_int, c_void, CStr};
use std::io::Write;
use std::os::fd::FromRawFd;
use std::ptr;
use std::slice;

use crate::cache::{with_global_state, BLOCK_SIZE, CTRL_COEFFS_OFFSET};
use crate::ffi::*;
use crate::params::{handle_get_param, handle_set_param};

const MAX_CHUNK_FRAMES: usize = 1024;
const PASSTHROUGH_CHUNK_FRAMES: usize = 256;
const LIMITER_STATE_SIZE: usize = 0x9400; // 37,888 bytes required by InitializeDTSLimiterF32/DTSLimiterF32
const STATE_UNINIT: i32 = 0;
const STATE_INITIALIZED: i32 = 1;
const STATE_ENABLED: i32 = 2;

#[repr(C, align(16))]
pub struct AlignedLimiter([u8; LIMITER_STATE_SIZE]);

#[repr(C)]
pub struct DtsHandle {
    pub vtable: *const EffectInterfaceS,
    pub obj: *mut DtsObject,
}

#[repr(C)]
pub struct DtsObject {
    pub state: i32,
    pub session_id: i32,
    pub io_id: i32,
    pub sampling_rate: u32,
    pub in_ch_mask: u32,
    pub out_ch_mask: u32,
    pub in_ch_count: usize,
    pub in_format: u8,
    pub out_format: u8,
    pub out_access_mode: u8,
    pub pipeline: *mut c_void,
    pub iface: DtsPppApiInterface,
    pub limiter: AlignedLimiter,
    pub planar_in: [[f32; MAX_CHUNK_FRAMES]; 8],
    pub planar_out: [[f32; MAX_CHUNK_FRAMES]; 8],
    pub applied_revision: u64,
    pub has_last_applied: bool,
    pub last_applied_block: [u8; BLOCK_SIZE],
    pub has_last_applied_header: bool,
    pub last_applied_header: [u8; 20],
    pub proc_calls: u64,
}

impl DtsObject {
    fn new_boxed(session_id: i32, io_id: i32) -> Box<Self> {
        Box::new(Self {
            state: STATE_UNINIT,
            session_id,
            io_id,
            sampling_rate: 48000,
            in_ch_mask: 3, // AUDIO_CHANNEL_OUT_STEREO
            out_ch_mask: 3,
            in_ch_count: 2,
            in_format: AUDIO_FORMAT_PCM_FLOAT,
            out_format: AUDIO_FORMAT_PCM_FLOAT,
            out_access_mode: EFFECT_BUFFER_ACCESS_WRITE,
            pipeline: ptr::null_mut(),
            iface: DtsPppApiInterface {
                pipeline: ptr::null_mut(),
                get_sizeof: Some(DTS_EaglePipeline_API_GetSizeof),
                create: Some(DTS_EaglePipeline_API_Create),
                destroy: Some(DTS_EaglePipeline_API_Destroy),
                initialize: Some(DTS_EaglePipeline_API_Initialize),
                deinitialize: Some(DTS_EaglePipeline_API_Deinitialize),
                get_param: Some(DTS_EaglePipeline_API_GetParam),
                set_param: Some(DTS_EaglePipeline_API_SetParam),
                process: Some(DTS_EaglePipeline_API_Process),
            },
            limiter: AlignedLimiter([0u8; LIMITER_STATE_SIZE]),
            planar_in: [[0.0f32; MAX_CHUNK_FRAMES]; 8],
            planar_out: [[0.0f32; MAX_CHUNK_FRAMES]; 8],
            applied_revision: 0,
            has_last_applied: false,
            last_applied_block: [0u8; BLOCK_SIZE],
            has_last_applied_header: false,
            last_applied_header: [0u8; 20],
            proc_calls: 0,
        })
    }
}

pub static DTS_INTERFACE: EffectInterfaceS = EffectInterfaceS {
    process: Some(dts_process),
    command: Some(dts_command),
    get_descriptor: Some(dts_get_descriptor),
    process_reverse: None,
};

pub fn fill_descriptor(desc: &mut EffectDescriptor) {
    desc.type_uuid = DTS_TYPE_UUID;
    desc.uuid = DTS_IMPL_UUID;
    desc.api_version = EFFECT_CONTROL_API_VERSION;
    desc.flags = EFFECT_DESCRIPTOR_FLAGS;
    desc.cpu_load = 0;
    desc.memory_usage = 0;
    desc.name = [0u8; 64];
    desc.implementor = [0u8; 64];
    let name = b"DTS Audio";
    desc.name[..name.len()].copy_from_slice(name);
    let impl_str = b"Xperi Corp";
    desc.implementor[..impl_str.len()].copy_from_slice(impl_str);
}

pub unsafe fn create_effect_instance(
    uuid: *const EffectUuid,
    session_id: i32,
    io_id: i32,
    p_handle: *mut *mut *const EffectInterfaceS,
) -> i32 {
    if uuid.is_null() || p_handle.is_null() {
        return EINVAL;
    }
    if *uuid != DTS_IMPL_UUID {
        return ENOENT;
    }

    let mut obj = DtsObject::new_boxed(session_id, io_id);
    if session_id != -22 {
        let rc = init_eagle_pipeline(&mut obj);
        if rc < 0 {
            return rc;
        }
    }
    obj.state = STATE_INITIALIZED;

    let obj_ptr = Box::into_raw(obj);
    let handle = Box::new(DtsHandle {
        vtable: &DTS_INTERFACE,
        obj: obj_ptr,
    });
    *p_handle = Box::into_raw(handle) as *mut *const EffectInterfaceS;
    log_info(&format!(
        "DtsAudioLib_Create(session={session_id}, io=0x{io_id:x}) OK"
    ));
    0
}

pub unsafe fn release_effect_instance(handle: *mut *const EffectInterfaceS) -> i32 {
    if handle.is_null() {
        return EINVAL;
    }
    let h = Box::from_raw(handle as *mut DtsHandle);
    if !h.obj.is_null() {
        let mut obj = Box::from_raw(h.obj);
        if !obj.pipeline.is_null() {
            DTS_EaglePipeline_API_Destroy(obj.pipeline);
            obj.pipeline = ptr::null_mut();
            obj.iface.pipeline = ptr::null_mut();
        }
    }
    0
}

unsafe fn init_eagle_pipeline(obj: &mut DtsObject) -> i32 {
    if obj.pipeline.is_null() {
        let rc = DTS_EaglePipeline_API_Create(&mut obj.iface);
        obj.pipeline = obj.iface.pipeline;
        if rc != 0 || obj.pipeline.is_null() {
            log_err(&format!("DTS_EaglePipeline_API_Create failed: {rc}"));
            return EPERM;
        }
    } else {
        let _ = DTS_EaglePipeline_API_Deinitialize(obj.pipeline);
        let rc = DTS_EaglePipeline_API_Initialize(obj.pipeline);
        if rc != 0 {
            log_warn(&format!("DTS_EaglePipeline_API_Initialize returned {rc}"));
        }
    }

    let lic_path = b"/vendor/etc/dts/dts-eagle.lic\0";
    let lic_rc = DTS_Eagle_API_InstallLicense(
        obj.pipeline,
        lic_path.as_ptr() as *const c_char,
        0,
        0,
    );
    with_global_state(|st| {
        st.settings.license_status = lic_rc;
        if let (Some(ver), Some(desc)) = (
            query_eagle_str(obj.pipeline, EAGLE_PARAM_VERSION),
            query_eagle_str(obj.pipeline, EAGLE_PARAM_DESCRIPTION),
        ) {
            st.settings.versions_summary = format!(
                "EagleVersion={ver};EagleDescription={desc};EagleNewMBHLVersion=MbhlV2;EaglePlatformVersion=T1_25-E2_0"
            );
        }
    });
    if lic_rc != 0 {
        log_err(&format!(
            "DTS_Eagle_API_InstallLicense failed with {lic_rc} (check ro.vendor.dts.model)"
        ));
        DTS_EaglePipeline_API_Destroy(obj.pipeline);
        obj.pipeline = ptr::null_mut();
        obj.iface.pipeline = ptr::null_mut();
        return lic_rc;
    }

    obj.limiter.0.fill(0);
    obj.limiter.0[0xc..0x10].copy_from_slice(&1.0f32.to_le_bytes());
    InitializeDTSLimiterF32(obj.limiter.0.as_mut_ptr());
    init_limiter_constants(obj);
    obj.has_last_applied = false;
    obj.has_last_applied_header = false;
    set_eagle_sr_and_mask(obj, obj.sampling_rate, obj.in_ch_mask);
    0
}

unsafe fn init_limiter_constants(obj: &mut DtsObject) {
    let _ = match obj.sampling_rate {
        88200 | 96000 => DTS_LimiterF32_InitConstants96k(obj.limiter.0.as_mut_ptr()),
        176400 | 192000 => DTS_LimiterF32_InitConstants192k(obj.limiter.0.as_mut_ptr()),
        _ => DTS_LimiterF32_InitConstants48k(obj.limiter.0.as_mut_ptr()),
    };
}

unsafe fn query_eagle_str(pipeline: *mut c_void, id: u32) -> Option<String> {
    let mut ptr_val: *const c_char = ptr::null();
    let rc = DTS_EaglePipeline_API_GetParam(
        pipeline,
        id,
        &mut ptr_val as *mut *const c_char as *mut c_void,
    );
    if rc == 0 && !ptr_val.is_null() {
        Some(CStr::from_ptr(ptr_val).to_string_lossy().into_owned())
    } else {
        None
    }
}

unsafe fn set_eagle_sr_and_mask(obj: &mut DtsObject, sr: u32, ch_mask: u32) {
    if obj.pipeline.is_null() {
        return;
    }
    let sr_pair: [u32; 2] = [0, sr];
    let _ = DTS_EaglePipeline_API_SetParam(
        obj.pipeline,
        EAGLE_PARAM_SR_IN,
        sr_pair.as_ptr().add(1) as *const c_void,
    );

    let dts_mask: u64 = match ch_mask {
        1 => 1,
        0x33 => 0x1f,
        0x3f => 0x3f,
        0x603 => 0x607,
        0x60f => 0x627,
        0x63f => 0x7a7,
        _ => 6, // stereo
    };
    let _ = DTS_EaglePipeline_API_SetParam(
        obj.pipeline,
        EAGLE_PARAM_CH_MASK_IN,
        &dts_mask as *const u64 as *const c_void,
    );
}

unsafe fn configure_effect(obj: &mut DtsObject, cfg: &EffectConfig) -> i32 {
    let in_sr = cfg.input_cfg.sampling_rate;
    let out_sr = cfg.output_cfg.sampling_rate;
    if in_sr == 0 || out_sr == 0 || in_sr != out_sr {
        return EINVAL;
    }
    if cfg.output_cfg.channels != 3 {
        return EINVAL;
    }
    let ch_count = channel_count_from_mask(cfg.input_cfg.channels);
    if !(1..=8).contains(&ch_count) {
        return EINVAL;
    }

    obj.in_format = cfg.input_cfg.format;
    obj.out_format = cfg.output_cfg.format;
    obj.out_access_mode = cfg.output_cfg.access_mode;
    obj.in_ch_mask = cfg.input_cfg.channels;
    obj.out_ch_mask = cfg.output_cfg.channels;
    obj.in_ch_count = ch_count;

    if obj.sampling_rate != in_sr {
        obj.sampling_rate = in_sr;
        if !obj.pipeline.is_null() {
            init_limiter_constants(obj);
        }
    }
    obj.has_last_applied = false;
    obj.has_last_applied_header = false;
    set_eagle_sr_and_mask(obj, in_sr, cfg.input_cfg.channels);
    with_global_state(|st| {
        st.settings.dirty = true;
        st.revision = st.revision.wrapping_add(1);
    });
    0
}

fn channel_count_from_mask(mask: u32) -> usize {
    let bits = if (mask >> 30) == 2 {
        mask & 0x3fff_ffff
    } else if (mask >> 30) == 0 {
        mask & 0x33ff_ffff
    } else {
        0
    };
    bits.count_ones() as usize
}

pub unsafe extern "C" fn dts_get_descriptor(
    self_handle: *mut *const EffectInterfaceS,
    p_descriptor: *mut EffectDescriptor,
) -> c_int {
    if self_handle.is_null() || p_descriptor.is_null() {
        return EINVAL;
    }
    let h = &*(self_handle as *const DtsHandle);
    if h.obj.is_null() || (*h.obj).state == STATE_UNINIT {
        return EINVAL;
    }
    fill_descriptor(&mut *p_descriptor);
    0
}

pub unsafe extern "C" fn dts_command(
    self_handle: *mut *const EffectInterfaceS,
    cmd_code: u32,
    cmd_size: u32,
    p_cmd_data: *mut c_void,
    reply_size: *mut u32,
    p_reply_data: *mut c_void,
) -> c_int {
    if self_handle.is_null() {
        return EINVAL;
    }
    let h = &*(self_handle as *const DtsHandle);
    if h.obj.is_null() {
        return EINVAL;
    }
    let obj = &mut *h.obj;
    if obj.state == STATE_UNINIT {
        return EINVAL;
    }

    match cmd_code {
        EFFECT_CMD_INIT => {
            if reply_size.is_null() || p_reply_data.is_null() || *reply_size != 4 {
                return EINVAL;
            }
            let rc = if obj.session_id != -22 {
                init_eagle_pipeline(obj)
            } else {
                0
            };
            *(p_reply_data as *mut i32) = rc;
            0
        }
        EFFECT_CMD_SET_CONFIG => {
            if reply_size.is_null()
                || p_reply_data.is_null()
                || p_cmd_data.is_null()
                || cmd_size != std::mem::size_of::<EffectConfig>() as u32
                || *reply_size != 4
            {
                return EINVAL;
            }
            if obj.session_id == -22 {
                *(p_reply_data as *mut i32) = 0;
                return 0;
            }
            let cfg = &*(p_cmd_data as *const EffectConfig);
            *(p_reply_data as *mut i32) = configure_effect(obj, cfg);
            0
        }
        EFFECT_CMD_RESET | EFFECT_CMD_SET_CONFIG_REVERSE | EFFECT_CMD_SET_INPUT_DEVICE => 0,
        EFFECT_CMD_ENABLE => {
            if reply_size.is_null() || p_reply_data.is_null() || *reply_size != 4 {
                return EINVAL;
            }
            if obj.state != STATE_INITIALIZED {
                return -38;
            }
            obj.state = STATE_ENABLED;
            *(p_reply_data as *mut i32) = 0;
            0
        }
        EFFECT_CMD_DISABLE => {
            if reply_size.is_null() || p_reply_data.is_null() || *reply_size != 4 {
                return EINVAL;
            }
            if obj.state != STATE_ENABLED {
                return -38;
            }
            obj.state = STATE_INITIALIZED;
            *(p_reply_data as *mut i32) = 0;
            0
        }
        EFFECT_CMD_SET_PARAM => {
            if reply_size.is_null()
                || p_reply_data.is_null()
                || p_cmd_data.is_null()
                || cmd_size < 16
                || *reply_size != 4
            {
                return EINVAL;
            }
            let ep = &*(p_cmd_data as *const EffectParam);
            if ep.psize != 4 || (cmd_size as usize) < 16 + ep.vsize as usize {
                return EINVAL;
            }
            let param_id = ptr::read_unaligned(ep.data.as_ptr() as *const i32);
            let val_ptr = ep.data.as_ptr().add(4);
            *(p_reply_data as *mut i32) = handle_set_param(obj, param_id, val_ptr, ep.vsize);
            0
        }
        EFFECT_CMD_SET_PARAM_DEFERRED | EFFECT_CMD_SET_PARAM_COMMIT => 0,
        EFFECT_CMD_GET_PARAM => {
            if reply_size.is_null()
                || p_reply_data.is_null()
                || p_cmd_data.is_null()
                || cmd_size < 16
                || *reply_size < 20
            {
                return EINVAL;
            }
            let psize = ptr::read_unaligned((p_cmd_data as *const u8).add(4) as *const u32);
            let padded = (psize + 3) & !3;
            let header_len = 12 + padded as usize;
            if (*reply_size as usize) < header_len + 4 {
                return EINVAL;
            }
            ptr::copy_nonoverlapping(
                p_cmd_data as *const u8,
                p_reply_data as *mut u8,
                12 + psize as usize,
            );
            let out_base = p_reply_data as *mut u8;
            let p_param = out_base.add(12);
            let p_vsize = out_base.add(8) as *mut u32;
            let p_val = out_base.add(header_len);
            let mut avail_vsize = *reply_size - header_len as u32;
            let status = handle_get_param(obj, p_param, &mut avail_vsize, p_val);
            ptr::write_unaligned(out_base as *mut i32, status);
            ptr::write_unaligned(p_vsize, avail_vsize);
            *reply_size = header_len as u32 + avail_vsize;
            0
        }
        EFFECT_CMD_SET_DEVICE | EFFECT_CMD_SET_AUDIO_MODE => {
            if cmd_size != 4 || p_cmd_data.is_null() {
                return EINVAL;
            }
            if cmd_code == EFFECT_CMD_SET_DEVICE {
                let mask = *(p_cmd_data as *const u32);
                if mask != 0x8000 {
                    with_global_state(|st| {
                        if st.active_device_mask != mask {
                            st.active_device_mask = mask;
                            st.settings.dirty = true;
                            st.revision = st.revision.wrapping_add(1);
                        }
                    });
                }
            }
            0
        }
        EFFECT_CMD_SET_VOLUME => {
            if cmd_size != 8 || p_cmd_data.is_null() {
                return EINVAL;
            }
            0
        }
        EFFECT_CMD_DUMP => {
            if cmd_size == 4 && !p_cmd_data.is_null() {
                let fd = *(p_cmd_data as *const i32);
                if fd >= 0 {
                    let (en, by) = with_global_state(|st| {
                        (
                            if st.settings.hpx_enabled { 'Y' } else { 'N' },
                            if st.settings.bypass_enabled { 'Y' } else { 'N' },
                        )
                    });
                    let mut f = std::mem::ManuallyDrop::new(std::fs::File::from_raw_fd(fd));
                    let _ = writeln!(f, "\t\tDTS Enabled: {en}, DTS Bypass: {by}");
                }
            }
            0
        }
        _ => EINVAL,
    }
}

pub unsafe extern "C" fn dts_process(
    self_handle: *mut *const EffectInterfaceS,
    in_buf: *mut AudioBuffer,
    out_buf: *mut AudioBuffer,
) -> c_int {
    if self_handle.is_null() || in_buf.is_null() || out_buf.is_null() {
        return EINVAL;
    }
    let h = &*(self_handle as *const DtsHandle);
    if h.obj.is_null() {
        return EINVAL;
    }
    let obj = &mut *h.obj;
    if obj.state == STATE_UNINIT {
        return EINVAL;
    }

    let in_b = &*in_buf;
    let out_b = &mut *out_buf;
    if in_b.data.raw.is_null()
        || out_b.data.raw.is_null()
        || in_b.frame_count != out_b.frame_count
    {
        return EINVAL;
    }

    let frames = in_b.frame_count;
    let in_ch = obj.in_ch_count.clamp(1, 8);

    if obj.state != STATE_ENABLED {
        passthrough_audio(in_b, out_b, obj.in_format, obj.out_format, in_ch, obj.out_access_mode);
        return 0;
    }

    // Sync cache block to Eagle pipeline if dirty or not yet applied on this instance
    let (bypass, block_copy) = with_global_state(|st| {
        let bypass = st.settings.bypass_enabled && !st.settings.hpx_enabled;
        let mut copy = None;
        if !bypass
            && !obj.pipeline.is_null()
            && (!obj.has_last_applied || obj.applied_revision != st.revision)
        {
            let idx = st.block_for_device(st.active_device_mask, obj.sampling_rate);
            copy = Some((st.blocks[idx], st.revision));
            st.settings.dirty = false;
        }
        (bypass, copy)
    });

    if let Some((blk, rev)) = block_copy {
        apply_block_to_pipeline(obj, &blk, rev);
    }

    if bypass || obj.pipeline.is_null() {
        passthrough_audio(in_b, out_b, obj.in_format, obj.out_format, in_ch, obj.out_access_mode);
        return 0;
    }

    let mut offset = 0usize;
    while offset < frames {
        let chunk = (frames - offset).min(MAX_CHUNK_FRAMES);
        deinterleave_to_planar(in_b, offset, chunk, in_ch, obj.in_format, &mut obj.planar_in);
        if chunk < MAX_CHUNK_FRAMES {
            for c in 0..in_ch {
                obj.planar_in[c][chunk..].fill(0.0);
            }
        }

        let mut lim_ptrs: [*mut f32; 8] = [ptr::null_mut(); 8];
        for c in 0..in_ch {
            lim_ptrs[c] = obj.planar_in[c].as_mut_ptr();
        }
        DTSLimiterF32(
            lim_ptrs.as_ptr(),
            in_ch as u32,
            chunk as u32,
            obj.limiter.0.as_mut_ptr(),
        );

        let base_in = obj.planar_in[0].as_ptr();
        let mut in_ptrs: [*const f32; 8] = [base_in; 8];
        for c in 0..in_ch {
            in_ptrs[c] = obj.planar_in[c].as_ptr();
        }

        let mut out_ptrs: [*mut f32; 8] = [ptr::null_mut(); 8];
        for c in 0..8 {
            out_ptrs[c] = obj.planar_out[c].as_mut_ptr();
        }

        let rc = DTS_EaglePipeline_API_Process(
            obj.pipeline,
            in_ptrs.as_ptr(),
            1,
            EAGLE_PCM_FORMAT_F32,
            out_ptrs.as_ptr(),
            1,
            EAGLE_PCM_FORMAT_F32,
            chunk as u32,
        );
        if rc != 0 {
            log_warn(&format!("DTS_EaglePipeline_API_Process returned {rc}"));
            passthrough_audio(in_b, out_b, obj.in_format, obj.out_format, in_ch, obj.out_access_mode);
            return 0;
        }

        interleave_from_planar(
            &obj.planar_out,
            out_b,
            offset,
            chunk,
            obj.out_format,
            obj.out_access_mode,
        );
        offset += chunk;
    }

    obj.proc_calls = obj.proc_calls.wrapping_add(1);
    0
}

unsafe fn apply_block_to_pipeline(obj: &mut DtsObject, blk: &[u8; BLOCK_SIZE], rev: u64) {
    if obj.pipeline.is_null() {
        return;
    }

    if !obj.has_last_applied_header || obj.last_applied_header != blk[0..20] {
        let mut h0 = u32::from_le_bytes([blk[4], blk[5], blk[6], blk[7]]);
        if h0 == 0 {
            h0 = 1;
        }
        let h1 = u32::from_le_bytes([blk[8], blk[9], blk[10], blk[11]]);
        let mut h2 = u32::from_le_bytes([blk[12], blk[13], blk[14], blk[15]]);
        if h2 == 0 {
            h2 = 1;
        }
        let h4: u32 = 0;

        let ok = DTS_EaglePipeline_API_SetParam(
            obj.pipeline,
            EAGLE_PARAM_HEADER_0,
            &h0 as *const u32 as *const c_void,
        ) == 0
            && DTS_EaglePipeline_API_SetParam(
                obj.pipeline,
                EAGLE_PARAM_HEADER_1,
                &h1 as *const u32 as *const c_void,
            ) == 0
            && DTS_EaglePipeline_API_SetParam(
                obj.pipeline,
                EAGLE_PARAM_HEADER_2,
                &h2 as *const u32 as *const c_void,
            ) == 0
            && DTS_EaglePipeline_API_SetParam(
                obj.pipeline,
                EAGLE_PARAM_HEADER_4,
                &h4 as *const u32 as *const c_void,
            ) == 0;
        if ok {
            obj.last_applied_header.copy_from_slice(&blk[0..20]);
            obj.has_last_applied_header = true;
        }
    }

    if obj.has_last_applied
        && obj.last_applied_block[CTRL_COEFFS_OFFSET..] == blk[CTRL_COEFFS_OFFSET..]
    {
        obj.applied_revision = rev;
        return;
    }

    let (param_id, param_ptr) = if obj.has_last_applied {
        let prev = &obj.last_applied_block;
        let dialog_changed = prev[0x20..0x22] != blk[0x20..0x22];
        let bass_changed = prev[0xc4..0xc8] != blk[0xc4..0xc8];
        let geq_changed = prev[0xe4..0xfc] != blk[0xe4..0xfc];
        let other_changed = prev[0x14..0x20] != blk[0x14..0x20]
            || prev[0x22..0xc4] != blk[0x22..0xc4]
            || prev[0xc8..0xe4] != blk[0xc8..0xe4]
            || prev[0xfc..BLOCK_SIZE] != blk[0xfc..BLOCK_SIZE];

        if !other_changed {
            match (dialog_changed, bass_changed, geq_changed) {
                (false, false, true) => {
                    let geq_type = i32::from_le_bytes([blk[0xdc], blk[0xdd], blk[0xde], blk[0xdf]]);
                    let pid = if geq_type == 1 {
                        EAGLE_PARAM_GEQ_5BAND_FAST
                    } else {
                        EAGLE_PARAM_GEQ_10BAND_FAST
                    };
                    (pid, blk[0xe0..].as_ptr() as *const c_void)
                }
                (true, false, false) => {
                    (EAGLE_PARAM_DIALOG_FAST, blk[0x20..].as_ptr() as *const c_void)
                }
                (false, true, false) => {
                    (EAGLE_PARAM_BASS_FAST, blk[0xc4..].as_ptr() as *const c_void)
                }
                _ => (
                    EAGLE_PARAM_CTRL_COEFFS_ALL,
                    blk[CTRL_COEFFS_OFFSET..].as_ptr() as *const c_void,
                ),
            }
        } else {
            (
                EAGLE_PARAM_CTRL_COEFFS_ALL,
                blk[CTRL_COEFFS_OFFSET..].as_ptr() as *const c_void,
            )
        }
    } else {
        (
            EAGLE_PARAM_CTRL_COEFFS_ALL,
            blk[CTRL_COEFFS_OFFSET..].as_ptr() as *const c_void,
        )
    };

    let rc = DTS_EaglePipeline_API_SetParam(obj.pipeline, param_id, param_ptr);
    if rc == 0 {
        obj.last_applied_block = *blk;
        obj.has_last_applied = true;
        obj.applied_revision = rev;
    } else {
        log_warn(&format!("Eagle SetParam(0x{param_id:x}) returned {rc}"));
        obj.has_last_applied = false;
    }
}

unsafe fn deinterleave_to_planar(
    in_b: &AudioBuffer,
    frame_offset: usize,
    frames: usize,
    channels: usize,
    fmt: u8,
    planar: &mut [[f32; MAX_CHUNK_FRAMES]; 8],
) {
    let base = frame_offset * channels;
    match fmt {
        AUDIO_FORMAT_PCM_16_BIT => {
            let src = slice::from_raw_parts(in_b.data.s16_ptr, in_b.frame_count * channels);
            for f in 0..frames {
                let idx = base + f * channels;
                for c in 0..channels {
                    planar[c][f] = src[idx + c] as f32 * (1.0 / 32768.0);
                }
            }
        }
        AUDIO_FORMAT_PCM_32_BIT => {
            let src = slice::from_raw_parts(in_b.data.s32_ptr, in_b.frame_count * channels);
            for f in 0..frames {
                let idx = base + f * channels;
                for c in 0..channels {
                    planar[c][f] = src[idx + c] as f32 * (1.0 / 2147483648.0);
                }
            }
        }
        _ => {
            let src = slice::from_raw_parts(in_b.data.f32_ptr, in_b.frame_count * channels);
            for f in 0..frames {
                let idx = base + f * channels;
                for c in 0..channels {
                    planar[c][f] = src[idx + c];
                }
            }
        }
    }
}

unsafe fn interleave_from_planar(
    planar: &[[f32; MAX_CHUNK_FRAMES]; 8],
    out_b: &mut AudioBuffer,
    frame_offset: usize,
    frames: usize,
    fmt: u8,
    access_mode: u8,
) {
    let base = frame_offset * 2;
    let accumulate = access_mode == EFFECT_BUFFER_ACCESS_ACCUMULATE;
    match fmt {
        AUDIO_FORMAT_PCM_16_BIT => {
            let dst = slice::from_raw_parts_mut(out_b.data.s16_ptr, out_b.frame_count * 2);
            for f in 0..frames {
                let l = (planar[0][f].clamp(-1.0, 1.0) * 32767.0) as i16;
                let r = (planar[1][f].clamp(-1.0, 1.0) * 32767.0) as i16;
                if accumulate {
                    dst[base + f * 2] = dst[base + f * 2].saturating_add(l);
                    dst[base + f * 2 + 1] = dst[base + f * 2 + 1].saturating_add(r);
                } else {
                    dst[base + f * 2] = l;
                    dst[base + f * 2 + 1] = r;
                }
            }
        }
        AUDIO_FORMAT_PCM_32_BIT => {
            let dst = slice::from_raw_parts_mut(out_b.data.s32_ptr, out_b.frame_count * 2);
            for f in 0..frames {
                let l = (planar[0][f].clamp(-1.0, 1.0) * 2147483647.0) as i32;
                let r = (planar[1][f].clamp(-1.0, 1.0) * 2147483647.0) as i32;
                if accumulate {
                    dst[base + f * 2] = dst[base + f * 2].saturating_add(l);
                    dst[base + f * 2 + 1] = dst[base + f * 2 + 1].saturating_add(r);
                } else {
                    dst[base + f * 2] = l;
                    dst[base + f * 2 + 1] = r;
                }
            }
        }
        _ => {
            let dst = slice::from_raw_parts_mut(out_b.data.f32_ptr, out_b.frame_count * 2);
            for f in 0..frames {
                if accumulate {
                    dst[base + f * 2] += planar[0][f];
                    dst[base + f * 2 + 1] += planar[1][f];
                } else {
                    dst[base + f * 2] = planar[0][f];
                    dst[base + f * 2 + 1] = planar[1][f];
                }
            }
        }
    }
}

unsafe fn passthrough_audio(
    in_b: &AudioBuffer,
    out_b: &mut AudioBuffer,
    in_fmt: u8,
    out_fmt: u8,
    in_ch: usize,
    access_mode: u8,
) {
    let frames = in_b.frame_count;
    if in_fmt == out_fmt && in_ch == 2 && access_mode != EFFECT_BUFFER_ACCESS_ACCUMULATE {
        if in_b.data.u8_ptr == out_b.data.u8_ptr {
            return;
        }
        let sample_bytes = match in_fmt {
            AUDIO_FORMAT_PCM_16_BIT => 2,
            _ => 4,
        };
        ptr::copy(
            in_b.data.u8_ptr,
            out_b.data.u8_ptr,
            frames * 2 * sample_bytes,
        );
        return;
    }
    let mut tmp = [[0.0f32; MAX_CHUNK_FRAMES]; 8];
    let mut offset = 0;
    while offset < frames {
        let chunk = (frames - offset).min(PASSTHROUGH_CHUNK_FRAMES);
        deinterleave_to_planar(in_b, offset, chunk, in_ch, in_fmt, &mut tmp);
        if in_ch == 1 {
            let (ch0, ch1) = tmp.split_at_mut(1);
            ch1[0][..chunk].copy_from_slice(&ch0[0][..chunk]);
        }
        interleave_from_planar(&tmp, out_b, offset, chunk, out_fmt, access_mode);
        offset += chunk;
    }
}
