use std::io;

use anyhow::ensure;
use jni::errors::{ErrorPolicy, ThrowRuntimeExAndDefault};
use jni::objects::{JByteArray, JObject, JObjectArray, JString, JValue};
use jni::sys::{jboolean, jint, jlong};
use jni::{Env, EnvUnowned, jni_mangle, jni_sig, jni_str};

use crate::parcel::{self, ParcelData};
use crate::worker::protocol;
use crate::worker::{self, Worker};

fn parcel_pointer(env: &mut Env<'_>, parcel: &JObject<'_>) -> anyhow::Result<usize> {
    let value = env.get_field(parcel, jni_str!("mNativePtr"), jni_sig!("J"))?;
    let pointer = value.j()?;

    ensure!(pointer != 0, "Parcel pointer is null");

    // JNI stores pointer bits in a signed jlong, including the high-byte address tag.
    Ok(usize::try_from(pointer as u64)?)
}

fn marshall(env: &mut Env<'_>, parcel: &JObject<'_>) -> anyhow::Result<Vec<u8>> {
    let data = env
        .call_method(parcel, jni_str!("marshall"), jni_sig!("()[B"), &[])?
        .l()?;
    let data = JByteArray::cast_local(env, data)?;

    Ok(env.convert_byte_array(data)?)
}

fn unmarshall(env: &mut Env<'_>, parcel: &JObject<'_>, data: &[u8]) -> anyhow::Result<()> {
    let bytes = env.byte_array_from_slice(data)?;

    env.call_method(
        parcel,
        jni_str!("unmarshall"),
        jni_sig!("([BII)V"),
        &[
            JValue::Object(bytes.as_ref()),
            JValue::Int(0),
            JValue::Int(data.len() as jint),
        ],
    )?;
    env.call_method(
        parcel,
        jni_str!("setDataPosition"),
        jni_sig!("(I)V"),
        &[JValue::Int(0)],
    )?;

    Ok(())
}

fn start_worker<'local>(
    env: &mut Env<'local>,
    args: &JObjectArray<'local, JString<'local>>,
) -> anyhow::Result<jlong> {
    let length = args.len(env)?;
    let mut arguments = Vec::with_capacity(length);

    for index in 0..length {
        arguments.push(args.get_element(env, index)?.try_to_string(env)?);
    }

    let worker = Box::new(worker::start(&arguments)?);

    Ok(Box::into_raw(worker) as usize as jlong)
}

fn close_worker(handle: jlong) -> anyhow::Result<()> {
    ensure!(handle != 0, "worker handle is closed");

    // SAFETY: UnprivilegedWorker owns the handle and closes it after all requests finish.
    unsafe { drop(Box::from_raw(handle as usize as *mut Worker)) };

    Ok(())
}

fn exchange(
    env: &mut Env<'_>,
    handle: jlong,
    data: &JObject<'_>,
    reply: &JObject<'_>,
) -> anyhow::Result<()> {
    ensure!(handle != 0, "worker handle is closed");

    let pointer = parcel_pointer(env, data)?;
    let data = if parcel::has_objects(pointer)? {
        parcel::extract(pointer)?
    } else {
        ParcelData {
            data: marshall(env, data)?,
            offsets: Vec::new(),
        }
    };
    let frame = protocol::encode(&data)?;
    // SAFETY: UnprivilegedWorker serializes requests and holds the handle throughout this call.
    let worker = unsafe { &mut *(handle as usize as *mut Worker) };
    let result = (|| {
        let mut response = worker.exchange(&frame)?;
        let data = protocol::decode::<Vec<u8>>(&mut response)?;

        unmarshall(env, reply, &data)
    })();

    if result.is_err() {
        worker.abort();
    }

    result
}

fn recv_request(env: &mut Env<'_>, data: &JObject<'_>) -> anyhow::Result<bool> {
    let Some(request) = protocol::read::<ParcelData>(&mut io::stdin().lock())? else {
        return Ok(false);
    };

    if request.offsets.is_empty() {
        unmarshall(env, data, &request.data)?;
    } else {
        parcel::restore(parcel_pointer(env, data)?, &request)?;
    }

    Ok(true)
}

fn send_response(env: &mut Env<'_>, reply: &JObject<'_>) -> anyhow::Result<()> {
    let response = marshall(env, reply)?;

    protocol::write(&mut io::stdout().lock(), &response)
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn start_unprivileged_worker<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    args: JObjectArray<'caller, JString<'caller>>,
) -> jlong {
    env.with_env(|env| match start_worker(env, &args) {
        Ok(handle) => Ok(handle),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn close_unprivileged_worker<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
) {
    env.with_env(|env| match close_worker(handle) {
        Ok(()) => Ok(()),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn exchange_worker<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    handle: jlong,
    data: JObject<'caller>,
    reply: JObject<'caller>,
) {
    env.with_env(|env| match exchange(env, handle, &data, &reply) {
        Ok(()) => Ok(()),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn recv_worker_request<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    data: JObject<'caller>,
) -> jboolean {
    env.with_env(|env| match recv_request(env, &data) {
        Ok(found) => Ok(jboolean::from(found)),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[jni_mangle("xyz.mufanc.amic.misc.Native")]
pub fn send_worker_response<'caller>(
    mut env: EnvUnowned<'caller>,
    _this: JObject<'caller>,
    reply: JObject<'caller>,
) {
    env.with_env(|env| match send_response(env, &reply) {
        Ok(()) => Ok(()),
        Err(error) => ThrowRuntimeExAndDefault::on_error(env, &mut (), &*error),
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
