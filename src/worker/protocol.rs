use std::io::{BufRead, Write};

use anyhow::ensure;
use serde::Serialize;
use serde::de::DeserializeOwned;

pub const MAX_FRAME_SIZE: usize = 16 * 1024 * 1024;

pub fn encode<T: Serialize>(value: &T) -> anyhow::Result<Vec<u8>> {
    let frame = postcard::to_stdvec_cobs(value)?;

    ensure!(frame.len() <= MAX_FRAME_SIZE, "worker frame is too large");

    Ok(frame)
}

pub fn decode<T: DeserializeOwned>(frame: &mut [u8]) -> anyhow::Result<T> {
    Ok(postcard::from_bytes_cobs(frame)?)
}

pub fn read<T: DeserializeOwned>(reader: &mut impl BufRead) -> anyhow::Result<Option<T>> {
    let mut frame = Vec::new();

    loop {
        let available = reader.fill_buf()?;

        if available.is_empty() {
            ensure!(frame.is_empty(), "worker frame is truncated");

            return Ok(None);
        }

        let end = available.iter().position(|&byte| byte == 0);
        let count = end.map_or(available.len(), |index| index + 1);

        ensure!(
            count <= MAX_FRAME_SIZE - frame.len(),
            "worker frame is too large"
        );
        frame.extend_from_slice(&available[..count]);
        reader.consume(count);

        if end.is_some() {
            return Ok(Some(decode(&mut frame)?));
        }
    }
}

pub fn write<T: Serialize>(writer: &mut impl Write, value: &T) -> anyhow::Result<()> {
    writer.write_all(&encode(value)?)?;
    writer.flush()?;

    Ok(())
}
