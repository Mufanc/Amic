use std::env;
use std::fs;
use std::os::fd::AsRawFd;
use std::os::unix::process::CommandExt;
use std::process::Command;

use anyhow::bail;

mod misc;
mod native;
mod parcel;
mod worker;

const APP_PROCESS: &str = if cfg!(target_pointer_width = "64") {
    "/system/bin/app_process64"
} else {
    "/system/bin/app_process32"
};

static APK: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/amic.apk"));

fn main() -> anyhow::Result<()> {
    let apk = misc::create_sealed_memfd("amic.apk", APK, false)?;

    let mut command = Command::new(APP_PROCESS);
    let executable_path = fs::canonicalize("/proc/self/exe")?;

    if executable_path
        .as_os_str()
        .as_encoded_bytes()
        .iter()
        .any(|byte| matches!(byte, b' ' | b':'))
    {
        bail!("executable path contains an LD_PRELOAD separator");
    }

    let apk_fd = apk.as_raw_fd();

    command
        .env("LD_PRELOAD", &executable_path)
        .env("AMIC_LAUNCHER", &executable_path)
        .arg(format!("-Djava.class.path=/proc/self/fd/{apk_fd}"))
        .arg("/system/bin")
        .arg("xyz.mufanc.amic.Main");

    if env::var_os(worker::DROP_PRIVILEGES_ENV).is_some() {
        // SAFETY: the launcher is single-threaded here, before starting ART.
        unsafe { env::remove_var(worker::DROP_PRIVILEGES_ENV) };
        worker::prepare_for_worker(apk_fd)?;
    }

    command.args(env::args_os().skip(1));

    Err(command.exec().into())
}
