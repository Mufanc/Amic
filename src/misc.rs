use std::io::{Seek, Write};

use memfd::{FileSeal, Memfd, MemfdOptions};

pub fn create_sealed_memfd(
    name: &str,
    contents: &[u8],
    cloexec: bool,
) -> anyhow::Result<Memfd> {
    let memfd = MemfdOptions::default()
        .allow_sealing(true)
        .close_on_exec(cloexec)
        .create(name)?;

    memfd.as_file().write_all(contents)?;
    memfd.as_file().rewind()?;
    memfd.add_seals(&[
        FileSeal::SealGrow,
        FileSeal::SealShrink,
        FileSeal::SealSeal,
    ])?;

    Ok(memfd)
}
