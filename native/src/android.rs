//! JNI functions of `com.sanabelapps.ektebli.asr.Native`. Handles are boxed Rust values; Kotlin frees each once and
//! never uses one from two threads at a time (`Models` are the exception: shared by reference count).

use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::Arc;

use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jint, jlong, jstring};
use tinyasr::{Models, lid};

use crate::{Live, Recording, Update};

const SEP: char = '\u{1}';

fn guard<T: Default>(env: &mut JNIEnv, f: impl FnOnce(&mut JNIEnv) -> Result<T, String>) -> T {
    let r = catch_unwind(AssertUnwindSafe(|| f(env))).unwrap_or_else(|_| Err("speech engine error".into()));
    r.unwrap_or_else(|e| {
        let _ = env.throw_new("java/lang/IllegalStateException", e);
        T::default()
    })
}

fn string(env: &mut JNIEnv, s: &JString) -> Result<String, String> {
    env.get_string(s).map(Into::into).map_err(|e| e.to_string())
}

fn java(env: &mut JNIEnv, s: &str) -> Result<usize, String> {
    env.new_string(s).map(|s| s.into_raw() as usize).map_err(|e| e.to_string())
}

fn floats(env: &mut JNIEnv, a: &JFloatArray, n: jint) -> Result<Vec<f32>, String> {
    let mut v = vec![0.0; n.max(0) as usize];
    env.get_float_array_region(a, 0, &mut v).map_err(|e| e.to_string())?;
    Ok(v)
}

unsafe fn at<'a, T>(h: jlong) -> Result<&'a mut T, String> {
    unsafe { (h as *mut T).as_mut() }.ok_or_else(|| "closed".into())
}

fn boxed<T>(v: T) -> jlong {
    Box::into_raw(Box::new(v)) as jlong
}

unsafe fn drop_box<T>(h: jlong) {
    if h != 0 {
        drop(unsafe { Box::from_raw(h as *mut T) });
    }
}

/// Pins the calling thread to the fastest cores and returns how many there are (0: unknown).
/// See "Threads" in tinyasr.h: mixing big and little cores is slower than the big ones alone.
fn pin_to_big_cores() -> usize {
    let caps: Vec<u32> = (0..libc::CPU_SETSIZE as usize)
        .map_while(|i| std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{i}/cpu_capacity")).ok())
        .map(|s| s.trim().parse().unwrap_or(0))
        .collect();
    let max = caps.iter().copied().max().unwrap_or(0);
    if max == 0 {
        return 0;
    }
    unsafe {
        let mut set: libc::cpu_set_t = std::mem::zeroed();
        let big: Vec<usize> = (0..caps.len()).filter(|&i| caps[i] * 10 >= max * 9).collect();
        big.iter().for_each(|&i| libc::CPU_SET(i, &mut set));
        libc::sched_setaffinity(0, size_of::<libc::cpu_set_t>(), &set);
        big.len()
    }
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_pinThread(_: JNIEnv, _: JClass) -> jint {
    pin_to_big_cores() as jint
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_loadModels(
    mut env: JNIEnv, _: JClass, asr: JString, vad: JString, para: JString, threads: jint,
) -> jlong {
    guard(&mut env, |env| {
        let (asr, vad, para) = (string(env, &asr)?, string(env, &vad)?, string(env, &para)?);
        let mut m = Models::load_file(asr, vad)?;
        m.set_para_file(Some(para.as_ref()))?;
        m.set_threads(threads.clamp(1, 4) as usize);
        Ok(boxed(Arc::new(m)))
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_freeModels(_: JNIEnv, _: JClass, h: jlong) {
    unsafe { drop_box::<Arc<Models>>(h) }
}

fn encode(env: &mut JNIEnv, u: Update) -> Result<usize, String> {
    let mut s = format!("{}{SEP}{}", u.commit, u.partial);
    if let Some(all) = u.replace {
        s.push(SEP);
        s.push_str(&all);
    }
    java(env, &s)
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_liveNew(
    mut env: JNIEnv, _: JClass, models: jlong, lang: JString, low_cpu: jboolean,
) -> jlong {
    guard(&mut env, |env| {
        let lang = string(env, &lang)?;
        Ok(boxed(Live::new(unsafe { at::<Arc<Models>>(models)? }, &lang, low_cpu != 0)?))
    })
}

/// null: nothing changed; else commit SEP partial [SEP whole text].
#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_livePush(
    mut env: JNIEnv, _: JClass, h: jlong, pcm: JFloatArray, n: jint,
) -> jstring {
    guard(&mut env, |env| {
        let pcm = floats(env, &pcm, n)?;
        match unsafe { at::<Live>(h)? }.push(&pcm) {
            Some(u) => encode(env, u),
            None => Ok(0),
        }
    }) as jstring
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_liveFinish(mut env: JNIEnv, _: JClass, h: jlong) -> jstring {
    guard(&mut env, |env| {
        let u = unsafe { at::<Live>(h)? }.finish();
        encode(env, u)
    }) as jstring
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_liveFree(_: JNIEnv, _: JClass, h: jlong) {
    unsafe { drop_box::<Live>(h) }
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_fileNew(
    mut env: JNIEnv, _: JClass, models: jlong, lang: JString,
) -> jlong {
    guard(&mut env, |env| {
        let lang = string(env, &lang)?;
        Ok(boxed(Recording::new(unsafe { at::<Arc<Models>>(models)? }, &lang)?))
    })
}

/// n < 0: end of the audio.
#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_filePush(
    mut env: JNIEnv, _: JClass, h: jlong, pcm: JFloatArray, n: jint,
) {
    guard(&mut env, |env| {
        let r = unsafe { at::<Recording>(h)? };
        if n < 0 {
            r.finish();
        } else {
            r.push(&floats(env, &pcm, n)?);
        }
        Ok(())
    })
}

/// null: more audio needed (or all done); else start SEP end SEP text.
#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_fileNext(mut env: JNIEnv, _: JClass, h: jlong) -> jstring {
    guard(&mut env, |env| match unsafe { at::<Recording>(h)? }.next_piece() {
        Some(p) => java(env, &format!("{}{SEP}{}{SEP}{}", p.start, p.end, p.text)),
        None => Ok(0),
    }) as jstring
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_fileFree(_: JNIEnv, _: JClass, h: jlong) {
    unsafe { drop_box::<Recording>(h) }
}

/// Which of `candidates` (comma-separated) is spoken; "" when there is no speech. Loads the small model for one call.
#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_detectLanguage(
    mut env: JNIEnv, _: JClass, lid_path: JString, vad_path: JString, pcm: JFloatArray, n: jint, candidates: JString,
) -> jstring {
    guard(&mut env, |env| {
        let read = |p: String| std::fs::read(p).map_err(|e| e.to_string());
        let (model, vad) = (read(string(env, &lid_path)?)?, read(string(env, &vad_path)?)?);
        let mut m = lid::Model::from_bytes(&model)?;
        m.set_vad(&vad)?;
        let candidates = string(env, &candidates)?;
        let pcm = floats(env, &pcm, n)?;
        let found = m.detect(&pcm, &candidates.split(',').collect::<Vec<_>>());
        java(env, &found.map_or(String::new(), |(lang, _)| lang))
    }) as jstring
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_sanabelapps_ektebli_asr_Native_tashkeel(mut env: JNIEnv, _: JClass, text: JString) -> jstring {
    guard(&mut env, |env| {
        let text = string(env, &text)?;
        java(env, &crate::tashkeel::add_marks(&text))
    }) as jstring
}
