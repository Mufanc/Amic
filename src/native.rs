use std::fs::File;
use std::io::Read;
use std::os::fd::{BorrowedFd, FromRawFd, IntoRawFd};
use std::process::Stdio;

use anyhow::bail;
use jni::errors::{ErrorPolicy, ThrowRuntimeExAndDefault};
use jni::objects::{JObject, JObjectArray, JString};
use jni::sys::jint;
use jni::{EnvUnowned, jni_mangle, jni_sig, jni_str};

use crate::{misc, parcel, worker};

fn parcel_pointer(env: &mut jni::Env<'_>, parcel: &JObject<'_>) -> anyhow::Result<usize> {
    let value = env.get_field(parcel, jni_str!("mNativePtr"), jni_sig!("J"))?;
    let pointer = value.j()?;

    if pointer == 0 {
        bail!("Parcel pointer is null");
    }

    // JNI stores pointer bits in a signed jlong, including the high-byte address tag.
    Ok(usize::try_from(pointer as u64)?)
}

fn run_worker_process<'local>(
    env: &mut jni::Env<'local>,
    args: &JObjectArray<'local, JString<'local>>,
    stdin_fd: jint,
) -> anyhow::Result<JString<'local>> {
    let stdin = if stdin_fd == -1 {
        Stdio::null()
    } else {
        if stdin_fd < 0 {
            bail!("the file descriptor is invalid");
        }

        // SAFETY: the JNI caller keeps this descriptor open for the duration of the call.
        let fd = unsafe { BorrowedFd::borrow_raw(stdin_fd) };

        Stdio::from(File::from(fd.try_clone_to_owned()?))
    };
    let length = args.len(env)?;
    let mut arguments = Vec::with_capacity(length);

    for index in 0..length {
        arguments.push(args.get_element(env, index)?.try_to_string(env)?);
    }

    let output = worker::run(&arguments, stdin)?;

    Ok(JString::from_str(env, output)?)
}


fn extract_data<'local>(
    env: &mut jni::Env<'local>,
    parcel: &JObject<'local>,
) -> anyhow::Result<jint> {
    let pointer = parcel_pointer(env, parcel)?;
    let data = parcel::extract(pointer)?;

    Ok(misc::create_sealed_memfd("amic-parcel-data", &data, true)?.into_raw_fd())
}

fn restore_data<'local>(
    env: &mut jni::Env<'local>,
    parcel: &JObject<'local>,
    data_fd: jint,
) -> anyhow::Result<jint> {
    let pointer = parcel_pointer(env, parcel)?;

    if data_fd < 0 {
        bail!("the file descriptor is invalid");
    }

    // SAFETY: the JNI caller transfers ownership of this descriptor to Rust.
    let mut file = unsafe { File::from_raw_fd(data_fd) };
    let mut data = Vec::new();

    file.read_to_end(&mut data)?;
    parcel::restore(pointer, &data)?;

    Ok(0)
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn run_unprivileged_worker<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    args: JObjectArray<'caller, JString<'caller>>,
    stdin_fd: jint,
) -> JString<'caller> {
    env.with_env(|env| match run_worker_process(env, &args, stdin_fd) {
        Ok(output) => Ok(output),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn extract_parcel_data<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    parcel: JObject<'caller>,
) -> jint {
    env.with_env(|env| match extract_data(env, &parcel) {
        Ok(data_fd) => Ok(data_fd),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn restore_parcel_data<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    parcel: JObject<'caller>,
    data_fd: jint,
) -> jint {
    env.with_env(|env| match restore_data(env, &parcel, data_fd) {
        Ok(status) => Ok(status),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
