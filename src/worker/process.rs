use std::io::{ErrorKind, Read};
use std::process::{Command, Stdio};
use std::thread;
use std::time::{Duration, Instant};

use anyhow::{anyhow, bail, ensure};
use rustix::fs::{self, OFlags};

pub fn run(mut command: Command, timeout: Duration) -> anyhow::Result<String> {
    let mut child = command.stdout(Stdio::piped()).spawn()?;

    drop(command);

    let result = (|| {
        let mut stdout = child
            .stdout
            .take()
            .ok_or_else(|| anyhow!("the worker has no stdout pipe"))?;
        let flags = fs::fcntl_getfl(&stdout)?;

        fs::fcntl_setfl(&stdout, flags | OFlags::NONBLOCK)?;

        let deadline = Instant::now() + timeout;
        let mut output = Vec::new();
        let mut buffer = [0_u8; 8192];
        let mut eof = false;

        loop {
            ensure!(
                Instant::now() < deadline,
                "timed out waiting for the worker"
            );

            let read = if eof {
                0
            } else {
                match stdout.read(&mut buffer) {
                    Ok(0) => {
                        eof = true;
                        0
                    }
                    Ok(count) => {
                        output.extend_from_slice(&buffer[..count]);
                        count
                    }
                    Err(error) if error.kind() == ErrorKind::WouldBlock => 0,
                    Err(error) if error.kind() == ErrorKind::Interrupted => continue,
                    Err(error) => return Err(error.into()),
                }
            };

            if let Some(status) = child.try_wait()? {
                if !status.success() {
                    bail!("the worker failed with {status}");
                }

                if eof {
                    return Ok(String::from_utf8(output)?);
                }
            }

            if read == 0 {
                thread::sleep(Duration::from_millis(10));
            }
        }
    })();

    if result.is_err() && child.try_wait()?.is_none() {
        child.kill()?;
        child.wait()?;
    }

    result
}
