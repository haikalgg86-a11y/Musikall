use std::{ffi::{c_char, CStr, CString}, fs::File, path::Path};
use symphonia::core::{audio::{AudioBufferRef, SampleBuffer}, codecs::{Decoder as SymphoniaDecoder, DecoderOptions}, errors::Error, formats::{FormatOptions, FormatReader}, io::MediaSourceStream, meta::MetadataOptions, probe::Hint};

pub mod ring_buffer;

pub struct DecoderHandle {
    format: Box<dyn FormatReader>,
    decoder: Box<dyn SymphoniaDecoder>,
    track_id: u32,
    sample_rate: u32,
    total_frames: u64,
}

#[no_mangle]
pub extern "C" fn decoder_open(path: *const c_char) -> *mut DecoderHandle {
    if path.is_null() { return std::ptr::null_mut(); }
    let result = std::panic::catch_unwind(|| unsafe {
        let path = CStr::from_ptr(path).to_string_lossy();
        let file = File::open(Path::new(path.as_ref())).ok()?;
        let mut hint = Hint::new();
        if let Some(ext) = Path::new(path.as_ref()).extension().and_then(|e| e.to_str()) { hint.with_extension(ext); }
        let source = MediaSourceStream::new(Box::new(file), Default::default());
        let mut format = symphonia::default::get_probe().format(&hint, source, FormatOptions::default(), MetadataOptions::default()).ok()?.format;
        let track = format.default_track()?;
        let track_id = track.id;
        let sample_rate = track.codec_params.sample_rate?;
        let total_frames = track.codec_params.n_frames.unwrap_or(0);
        let decoder = symphonia::default::get_codecs().make(&track.codec_params, &DecoderOptions::default()).ok()?;
        Some(Box::into_raw(Box::new(DecoderHandle { format, decoder, track_id, sample_rate, total_frames })))
    });
    result.ok().flatten().unwrap_or(std::ptr::null_mut())
}

#[no_mangle] pub unsafe extern "C" fn decoder_get_sample_rate(h: *const DecoderHandle) -> u32 { h.as_ref().map_or(0, |h| h.sample_rate) }
#[no_mangle] pub unsafe extern "C" fn decoder_get_channels(_: *const DecoderHandle) -> u32 { 2 }
#[no_mangle] pub unsafe extern "C" fn decoder_get_total_frames(h: *const DecoderHandle) -> u64 { h.as_ref().map_or(0, |h| h.total_frames) }

#[no_mangle]
pub unsafe extern "C" fn decoder_decode_chunk(h: *mut DecoderHandle, out: *mut i16, max_frames: u32) -> u32 {
    if h.is_null() || out.is_null() { return 0; }
    let h = &mut *h;
    let out = std::slice::from_raw_parts_mut(out, max_frames as usize * 2);
    let mut written = 0;
    while written < max_frames as usize {
        let packet = match h.format.next_packet() { Ok(p) => p, Err(_) => break };
        if packet.track_id() != h.track_id { continue; }
        let decoded = match h.decoder.decode(&packet) { Ok(b) => b, Err(Error::DecodeError(_)) => continue, Err(Error::ResetRequired) => { h.decoder.reset(); continue; }, Err(_) => break };
        let spec = *decoded.spec();
        let mut converted = SampleBuffer::<i16>::new(decoded.capacity() as u64, spec);
        converted.copy_interleaved_ref(decoded);
        let samples = converted.samples();
        let frames = samples.len() / spec.channels.count();
        for frame in 0..frames.min(max_frames as usize - written) {
            let channels = spec.channels.count();
            out[(written + frame) * 2] = samples[frame * channels];
            out[(written + frame) * 2 + 1] = samples[frame * channels + if channels > 1 { 1 } else { 0 }];
        }
        written += frames.min(max_frames as usize - written);
    }
    written as u32
}

#[no_mangle]
pub unsafe extern "C" fn decoder_seek_to_frame(h: *mut DecoderHandle, frame: u64) -> i32 {
    if h.is_null() { return -1; }
    let h = &mut *h;
    let time = frame as f64 / h.sample_rate as f64;
    match h.format.seek(symphonia::core::formats::SeekMode::Accurate, symphonia::core::formats::SeekTo::Time { time: symphonia::core::units::Time::from(time), track_id: Some(h.track_id) }) {
        Ok(_) => { h.decoder.reset(); 0 }, Err(_) => -1,
    }
}

#[no_mangle] pub unsafe extern "C" fn decoder_close(h: *mut DecoderHandle) { if !h.is_null() { drop(Box::from_raw(h)); } }
