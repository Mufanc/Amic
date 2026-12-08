use anyhow::ensure;
use serde::{Deserialize, Serialize};

#[cxx::bridge(namespace = "amic::parcel")]
mod ffi {
    struct ParcelInfo {
        data_size: usize,
        object_count: usize,
    }

    unsafe extern "C++" {
        include!("parcel.h");

        unsafe fn parcel_info(parcel: usize) -> Result<ParcelInfo>;
        unsafe fn copy_parcel_data(
            parcel: usize,
            data: &mut [u8],
            offsets: &mut [u32],
        ) -> Result<()>;
        unsafe fn restore_parcel_data(parcel: usize, data: &[u8], offsets: &[u32]) -> Result<()>;
    }
}

#[derive(Serialize, Deserialize)]
struct ParcelData {
    data: Vec<u8>,
    offsets: Vec<u32>,
}

pub fn extract(parcel: usize) -> anyhow::Result<Vec<u8>> {
    let info = unsafe { ffi::parcel_info(parcel) }?;
    let mut parcel_data = ParcelData {
        data: vec![0_u8; info.data_size],
        offsets: vec![0_u32; info.object_count],
    };

    unsafe { ffi::copy_parcel_data(parcel, &mut parcel_data.data, &mut parcel_data.offsets) }?;

    Ok(postcard::to_stdvec(&parcel_data)?)
}

pub fn restore(parcel: usize, bytes: &[u8]) -> anyhow::Result<()> {
    let (parcel_data, remaining) = postcard::take_from_bytes::<ParcelData>(bytes)?;

    ensure!(remaining.is_empty(), "parcel data has trailing bytes");

    unsafe { ffi::restore_parcel_data(parcel, &parcel_data.data, &parcel_data.offsets) }?;

    Ok(())
}
