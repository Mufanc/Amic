use std::env;
use std::fs;
use std::io::{self, Seek, Write};
use std::os::fd::AsRawFd;
use std::os::unix::process::CommandExt;
use std::process::Command;

use memfd::{FileSeal, MemfdOptions};
use rustix::process;

const APP_PROCESS: &str = if cfg!(target_pointer_width = "64") {
    "/system/bin/app_process64"
} else {
    "/system/bin/app_process32"
};
static APK: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/amic.apk"));

fn main() -> io::Result<()> {
    let apk = MemfdOptions::default()
        .allow_sealing(true)
        .close_on_exec(false)
        .create("amic.apk")
        .map_err(io::Error::other)?;

    apk.as_file().write_all(APK)?;
    apk.as_file().rewind()?;
    apk.add_seals(&[
        FileSeal::SealWrite,
        FileSeal::SealGrow,
        FileSeal::SealShrink,
        FileSeal::SealSeal,
    ])
    .map_err(io::Error::other)?;

    let mut command = Command::new(APP_PROCESS);

    if !process::geteuid().is_root() {
        let executable_path = fs::canonicalize("/proc/self/exe")?;

        if executable_path
            .as_os_str()
            .as_encoded_bytes()
            .iter()
            .any(|byte| matches!(byte, b' ' | b':'))
        {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "executable path contains an LD_PRELOAD separator",
            ));
        }

        command.env("LD_PRELOAD", executable_path);
    }

    let apk_fd = apk.as_raw_fd();
    let error = command
        .arg(format!("-Djava.class.path=/proc/self/fd/{apk_fd}"))
        .arg("/system/bin")
        .arg("xyz.mufanc.amic.Main")
        .args(env::args_os().skip(1))
        .exec();

    Err(error)
}
