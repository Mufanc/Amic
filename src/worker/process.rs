use std::io::{ErrorKind, Read, Write};
use std::mem::{self, MaybeUninit};
use std::os::fd::{AsFd, BorrowedFd, RawFd};
use std::os::unix::process::CommandExt;
use std::process::{Child, ChildStdin, ChildStdout, Command, Stdio};
use std::thread;
use std::time::{Duration, Instant};

use anyhow::{bail, ensure};
use rustix::fs::{self, Mode, OFlags, RawDir};
use rustix::io::{self, FdFlags};

use super::protocol::MAX_FRAME_SIZE;

pub struct Worker {
    child: Child,
    stdin: Option<ChildStdin>,
    stdout: ChildStdout,
    pending: Vec<u8>,
    timeout: Duration,
}

impl Worker {
    pub fn spawn(mut command: Command, timeout: Duration) -> anyhow::Result<Self> {
        // SAFETY: the hook uses only stack storage and syscall wrappers after fork.
        unsafe {
            command.pre_exec(|| {
                let directory = fs::open(
                    c"/proc/self/fd",
                    OFlags::RDONLY | OFlags::DIRECTORY | OFlags::CLOEXEC,
                    Mode::empty(),
                )?;
                let mut buffer = [MaybeUninit::uninit(); 4096];
                let mut entries = RawDir::new(directory, &mut buffer);

                while let Some(entry) = entries.next() {
                    let Ok(fd) = entry?.file_name().to_str().unwrap().parse::<RawFd>() else {
                        continue;
                    };

                    if fd > 2 {
                        let fd = BorrowedFd::borrow_raw(fd);

                        // Keep the spawn error pipe usable until exec.
                        io::fcntl_setfd(fd, FdFlags::CLOEXEC)?;
                    }
                }

                Ok(())
            });
        }

        let mut child = command
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .spawn()?;
        let stdin = child.stdin.take().unwrap();
        let stdout = child.stdout.take().unwrap();
        let worker = Self {
            child,
            stdin: Some(stdin),
            stdout,
            pending: Vec::new(),
            timeout,
        };

        for fd in [
            worker.stdin.as_ref().unwrap().as_fd(),
            worker.stdout.as_fd(),
        ] {
            let flags = fs::fcntl_getfl(fd)?;

            fs::fcntl_setfl(fd, flags | OFlags::NONBLOCK)?;
        }

        Ok(worker)
    }

    pub fn exchange(&mut self, frame: &[u8]) -> anyhow::Result<Vec<u8>> {
        let deadline = Instant::now() + self.timeout;
        let stdin = self.stdin.as_mut().unwrap();
        let mut sent = 0;

        while sent < frame.len() {
            ensure!(Instant::now() < deadline, "timed out writing to the worker");

            match stdin.write(&frame[sent..]) {
                Ok(0) => bail!("worker input is closed"),
                Ok(count) => sent += count,
                Err(error) if error.kind() == ErrorKind::WouldBlock => {
                    thread::sleep(Duration::from_millis(10));
                }
                Err(error) if error.kind() == ErrorKind::Interrupted => continue,
                Err(error) => return Err(error.into()),
            }
        }

        let mut checked = 0;
        let mut buffer = [0_u8; 8192];

        loop {
            ensure!(
                Instant::now() < deadline,
                "timed out waiting for the worker"
            );

            if let Some(index) = self.pending[checked..].iter().position(|&byte| byte == 0) {
                let remaining = self.pending.split_off(checked + index + 1);

                return Ok(mem::replace(&mut self.pending, remaining));
            }

            checked = self.pending.len();

            match self.stdout.read(&mut buffer) {
                Ok(0) => bail!("the worker closed its output before replying"),
                Ok(count) => {
                    ensure!(
                        count <= MAX_FRAME_SIZE - self.pending.len(),
                        "worker frame is too large"
                    );
                    self.pending.extend_from_slice(&buffer[..count]);
                }
                Err(error) if error.kind() == ErrorKind::WouldBlock => {
                    thread::sleep(Duration::from_millis(10));
                }
                Err(error) if error.kind() == ErrorKind::Interrupted => continue,
                Err(error) => return Err(error.into()),
            }
        }
    }

    pub fn abort(&mut self) {
        let _ = self.child.kill();
        let _ = self.child.wait();
    }
}

impl Drop for Worker {
    fn drop(&mut self) {
        self.stdin.take();

        let deadline = Instant::now() + self.timeout;

        while Instant::now() < deadline {
            match self.child.try_wait() {
                Ok(Some(_)) => return,
                Ok(None) => thread::sleep(Duration::from_millis(10)),
                Err(_) => break,
            }
        }

        self.abort();
    }
}
