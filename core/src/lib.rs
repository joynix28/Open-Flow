//! Noyau audio d'Open Flow : du PCM 16 bits mono au WAV prêt à transcrire.
//!
//! Un seul code pour toutes les plateformes. Moins d'octets envoyés, c'est la
//! première source de vitesse : on coupe le silence, on remonte les voix faibles.

const FRAME_MS: usize = 20;
const MARGIN_FRAMES: usize = 8;
const TARGET_PEAK: f32 = 0.85;
const MAX_GAIN: f32 = 8.0;

/// Volume moyen, entre 0 et 1.
pub fn rms(pcm: &[i16]) -> f32 {
    if pcm.is_empty() {
        return 0.0;
    }
    let sum: f64 = pcm.iter().map(|&s| { let v = s as f64 / 32768.0; v * v }).sum();
    (sum / pcm.len() as f64).sqrt() as f32
}

/// Coupe le silence du début et de la fin. Le seuil suit le bruit de fond de la pièce.
pub fn trim_silence(pcm: &[i16], rate: usize) -> &[i16] {
    let frame = (rate * FRAME_MS / 1000).max(1);
    let levels: Vec<f32> = pcm.chunks_exact(frame).map(rms).collect();
    if levels.len() < 3 {
        return pcm;
    }
    let mut sorted = levels.clone();
    sorted.sort_by(f32::total_cmp);
    let threshold = (sorted[sorted.len() / 10] * 2.5).clamp(0.006, 0.02);
    let Some(first) = levels.iter().position(|&l| l >= threshold) else { return pcm };
    let last = levels.iter().rposition(|&l| l >= threshold).unwrap_or(first);
    let start = first.saturating_sub(MARGIN_FRAMES) * frame;
    let end = ((last + 1 + MARGIN_FRAMES) * frame).min(pcm.len());
    &pcm[start..end]
}

/// Remonte une voix faible sans jamais saturer ni amplifier un silence.
pub fn normalize(pcm: &[i16]) -> Vec<i16> {
    let peak = pcm.iter().map(|s| s.unsigned_abs()).max().unwrap_or(0) as f32 / 32768.0;
    if peak < 0.01 || peak >= TARGET_PEAK {
        return pcm.to_vec();
    }
    let gain = (TARGET_PEAK / peak).min(MAX_GAIN);
    pcm.iter().map(|&s| (s as f32 * gain).clamp(-32768.0, 32767.0) as i16).collect()
}

/// En-tête WAV et échantillons, PCM 16 bits mono.
pub fn encode_wav(pcm: &[i16], rate: u32) -> Vec<u8> {
    let data = (pcm.len() * 2) as u32;
    let mut out = Vec::with_capacity(44 + data as usize);
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&(36 + data).to_le_bytes());
    out.extend_from_slice(b"WAVEfmt ");
    out.extend_from_slice(&16u32.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&rate.to_le_bytes());
    out.extend_from_slice(&(rate * 2).to_le_bytes());
    out.extend_from_slice(&2u16.to_le_bytes());
    out.extend_from_slice(&16u16.to_le_bytes());
    out.extend_from_slice(b"data");
    out.extend_from_slice(&data.to_le_bytes());
    for s in pcm {
        out.extend_from_slice(&s.to_le_bytes());
    }
    out
}

/// Toute la chaîne : silence coupé, volume égalisé, WAV.
pub fn prepare(pcm: &[i16], rate: u32) -> Vec<u8> {
    encode_wav(&normalize(trim_silence(pcm, rate as usize)), rate)
}

#[cfg(target_os = "android")]
mod android {
    use jni::objects::{JByteArray, JClass};
    use jni::sys::{jbyteArray, jint};
    use jni::JNIEnv;

    #[no_mangle]
    pub extern "system" fn Java_com_botillon_flowscribe_audio_NativeAudio_prepare(
        env: JNIEnv, _class: JClass, pcm: JByteArray, rate: jint,
    ) -> jbyteArray {
        let Ok(bytes) = env.convert_byte_array(&pcm) else { return std::ptr::null_mut() };
        let samples: Vec<i16> = bytes.chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]])).collect();
        env.byte_array_from_slice(&super::prepare(&samples, rate as u32))
            .map(|a| a.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn voice(n: usize, amp: f32) -> Vec<i16> {
        (0..n).map(|i| ((i as f32 * 0.17).sin() * amp * 32767.0) as i16).collect()
    }

    #[test]
    fn coupe_le_silence_mais_garde_une_marge() {
        let mut pcm = vec![0i16; 16_000];
        pcm.extend(voice(16_000, 0.3));
        pcm.extend(vec![0i16; 16_000]);
        let out = trim_silence(&pcm, 16_000);
        assert!(out.len() > 16_000 && out.len() < 23_000, "{}", out.len());
    }

    #[test]
    fn garde_tout_quand_rien_ne_depasse() {
        assert_eq!(trim_silence(&vec![0i16; 8_000], 16_000).len(), 8_000);
    }

    #[test]
    fn remonte_sans_saturer() {
        let out = normalize(&voice(4_000, 0.2));
        let peak = out.iter().map(|s| s.unsigned_abs()).max().unwrap() as f32 / 32768.0;
        assert!((0.8..0.9).contains(&peak), "{peak}");
        assert_eq!(normalize(&[10, -10]), vec![10, -10]);
    }

    #[test]
    fn wav_bien_forme() {
        let w = encode_wav(&[1, -1], 16_000);
        assert_eq!(w.len(), 48);
        assert_eq!(&w[..4], b"RIFF");
        assert_eq!(u32::from_le_bytes(w[40..44].try_into().unwrap()), 4);
    }
}
