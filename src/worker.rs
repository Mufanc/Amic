use std::env;
use std::fs;
use std::os::fd::{BorrowedFd, RawFd};
use std::process::{Command, Stdio};
use std::time::Duration;

use anyhow::anyhow;
use rustix::fs::Mode;
use rustix::thread::{self, Gid, Uid};

mod process;

const WORKER_TIMEOUT: Duration = Duration::from_secs(10);
const WORKER_UID: u32 = 9999;

pub const DROP_PRIVILEGES_ENV: &str = "AMIC_DROP_PRIVILEGES";

pub fn run(args: &[String], stdin: Stdio) -> anyhow::Result<String> {
    let launcher =
        env::var_os("AMIC_LAUNCHER").ok_or_else(|| anyhow!("AMIC_LAUNCHER is not set"))?;
    let mut command = Command::new(launcher);

    command
        .env(DROP_PRIVILEGES_ENV, "1")
        .args(args)
        .stdin(stdin)
        .stderr(Stdio::inherit());

    process::run(command, WORKER_TIMEOUT)
}

pub fn prepare_for_worker(apk_fd: RawFd) -> anyhow::Result<()> {
    // ART requires read-only APK permissions for the worker UID.
    make_read_only(apk_fd)?;

    drop_privileges(WORKER_UID)?;
    close_inherited_fds(&[apk_fd])?;

    Ok(())
}

fn make_read_only(fd: RawFd) -> anyhow::Result<()> {
    // SAFETY: the launcher owns this descriptor until exec.
    let fd = unsafe { BorrowedFd::borrow_raw(fd) };

    rustix::fs::fchmod(fd, Mode::RUSR | Mode::RGRP | Mode::ROTH)?;

    Ok(())
}

fn drop_privileges(raw: u32) -> anyhow::Result<()> {
    let uid = Uid::from_raw(raw);
    let gid = Gid::from_raw(raw);

    thread::set_thread_groups(&[])?;
    thread::set_thread_res_gid(gid, gid, gid)?;
    thread::set_thread_res_uid(uid, uid, uid)?;
    thread::set_no_new_privs(true)?;

    Ok(())
}

fn close_inherited_fds(keep: &[RawFd]) -> anyhow::Result<()> {
    let mut fds = Vec::new();

    for entry in fs::read_dir("/proc/self/fd")? {
        let Some(fd) = entry?
            .file_name()
            .to_str()
            .and_then(|name| name.parse::<RawFd>().ok())
        else {
            continue;
        };

        fds.push(fd);
    }

    for fd in fds {
        if fd > 2 && !keep.contains(&fd) {
            // SAFETY: the descriptor is still open and is closed exactly once here.
            unsafe { rustix::io::close(fd) };
        }
    }

    Ok(())
}
